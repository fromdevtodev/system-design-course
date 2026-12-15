package com.fromdevtodev.northside.chat;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * A deliberately small WebSocket server (RFC 6455) so the idea is visible without a framework.
 * It handles the HTTP handshake, short text frames, ping and close. It does NOT handle fragmentation,
 * binary frames, payloads of 64 KB or more, extensions, TLS or authentication. Not for production.
 *
 * Text protocol, one message per frame:
 *   client to server:  SEND id|to|text      ACK conversation|id      READ conversation|id
 *   server to client:  SENT id|seq          MSG conversation|seq|id|sender|text
 * The user comes from the URL: ws://host:port/chat?user=leo
 */
public final class MiniWebSocketServer implements AutoCloseable {

    private static final String GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11";

    private final ChatServer chat;
    private final ServerSocket server;
    private final ExecutorService pool = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "ws");
        t.setDaemon(true);
        return t;
    });

    public MiniWebSocketServer(ChatServer chat, int port) throws IOException {
        this.chat = chat;
        this.server = new ServerSocket(port, 50, InetAddress.getLoopbackAddress());
        pool.submit(this::acceptLoop);
    }

    public int port() {
        return server.getLocalPort();
    }

    @Override
    public void close() throws IOException {
        server.close();
        pool.shutdownNow();
    }

    private void acceptLoop() {
        while (!server.isClosed()) {
            try {
                Socket s = server.accept();
                pool.submit(() -> serve(s));
            } catch (IOException e) {
                return;
            }
        }
    }

    private void serve(Socket socket) {
        String user = null;
        try (socket) {
            InputStream in = socket.getInputStream();
            OutputStream out = socket.getOutputStream();
            String head = readHead(in);
            String firstLine = head.substring(0, head.indexOf("\r\n"));
            user = queryUser(firstLine);
            String key = header(head, "Sec-WebSocket-Key");
            if (user == null || key == null) {
                out.write("HTTP/1.1 400 Bad Request\r\nConnection: close\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
                return;
            }
            String accept = Base64.getEncoder().encodeToString(
                    MessageDigest.getInstance("SHA-1").digest((key + GUID).getBytes(StandardCharsets.US_ASCII)));
            out.write(("HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n"
                    + "Sec-WebSocket-Accept: " + accept + "\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
            out.flush();

            Channel channel = e -> {
                Message m = e.message();
                try {
                    writeText(out, "MSG " + m.conversation() + "|" + e.seq() + "|" + m.id() + "|" + m.sender() + "|" + m.text());
                } catch (IOException io) {
                    throw new Channel.Closed(io.getMessage());
                }
            };
            chat.connect(user, channel);
            readLoop(in, out, user);
        } catch (Exception e) {
            // a dead or misbehaving connection simply ends here
        } finally {
            if (user != null) {
                chat.disconnect(user);
            }
        }
    }

    private void readLoop(InputStream in, OutputStream out, String user) throws IOException {
        while (true) {
            int b0 = in.read();
            if (b0 < 0) {
                return;
            }
            int opcode = b0 & 0x0F;
            int b1 = in.read();
            boolean masked = (b1 & 0x80) != 0;
            long len = b1 & 0x7F;
            if (len == 126) {
                len = (in.read() << 8) | in.read();
            } else if (len == 127) {
                return;                                   // large payloads are not supported here
            }
            byte[] mask = new byte[4];
            if (masked) {
                in.readNBytes(mask, 0, 4);
            }
            byte[] payload = in.readNBytes((int) len);
            if (masked) {
                for (int i = 0; i < payload.length; i++) {
                    payload[i] ^= mask[i % 4];
                }
            }
            if (opcode == 0x8) {                          // close
                synchronized (out) {
                    out.write(new byte[]{(byte) 0x88, 0});
                    out.flush();
                }
                return;
            } else if (opcode == 0x9) {                   // ping: answer with the same payload
                writeFrame(out, 0xA, payload);
            } else if (opcode == 0x1) {                   // text
                handle(user, new String(payload, StandardCharsets.UTF_8), out);
            }
        }
    }

    private void handle(String user, String text, OutputStream out) throws IOException {
        int space = text.indexOf(' ');
        String command = space < 0 ? text : text.substring(0, space);
        String[] a = (space < 0 ? "" : text.substring(space + 1)).split("\\|", 3);
        switch (command) {
            case "SEND" -> {
                ChatServer.Receipt r = chat.sendDirect(user, a[1], a[0], a[2]);
                writeText(out, "SENT " + a[0] + "|" + r.seq());
            }
            case "ACK" -> chat.onAck(user, a[0], a[1]);
            case "READ" -> chat.onRead(user, a[0], a[1]);
            default -> { }
        }
    }

    private static void writeText(OutputStream out, String text) throws IOException {
        writeFrame(out, 0x1, text.getBytes(StandardCharsets.UTF_8));
    }

    private static void writeFrame(OutputStream out, int opcode, byte[] payload) throws IOException {
        synchronized (out) {
            ByteArrayOutputStream f = new ByteArrayOutputStream();
            f.write(0x80 | opcode);
            if (payload.length < 126) {
                f.write(payload.length);
            } else {
                f.write(126);
                f.write(payload.length >> 8);
                f.write(payload.length & 0xFF);
            }
            f.write(payload);
            out.write(f.toByteArray());
            out.flush();
        }
    }

    private static String readHead(InputStream in) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        int c;
        while ((c = in.read()) >= 0) {
            b.write(c);
            byte[] x = b.toByteArray();
            int n = x.length;
            if (n >= 4 && x[n - 4] == '\r' && x[n - 3] == '\n' && x[n - 2] == '\r' && x[n - 1] == '\n') {
                break;
            }
            if (n > 16_384) {
                throw new IOException("header too large");
            }
        }
        return b.toString(StandardCharsets.ISO_8859_1);
    }

    private static String header(String head, String name) {
        for (String line : head.split("\r\n")) {
            int i = line.indexOf(':');
            if (i > 0 && line.substring(0, i).trim().equalsIgnoreCase(name)) {
                return line.substring(i + 1).trim();
            }
        }
        return null;
    }

    private static String queryUser(String requestLine) {
        int q = requestLine.indexOf("user=");
        if (q < 0) {
            return null;
        }
        String rest = requestLine.substring(q + 5);
        int end = rest.indexOf(' ');
        return end < 0 ? rest : rest.substring(0, end);
    }
}
