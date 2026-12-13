package com.quartermaster.app;

import org.json.JSONObject;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Function;
import javax.net.SocketFactory;

final class LocalLink implements AutoCloseable {
    static final int PORT = 37429;
    private static final int MAX_REQUEST = 8192;
    private static final int MAX_RESPONSE = 262144;
    private final ServerSocket server;

    LocalLink(Function<JSONObject, JSONObject> handler) throws IOException {
        server = new ServerSocket();
        try {
            server.setReuseAddress(true);
            server.bind(new InetSocketAddress(PORT));
        } catch (IOException error) {
            server.close();
            throw error;
        }
        Thread listener = new Thread(() -> listen(handler), "QuarterMaster local host");
        listener.setDaemon(true);
        listener.start();
    }

    private void listen(Function<JSONObject, JSONObject> handler) {
        while (!server.isClosed()) {
            try (Socket socket = server.accept()) {
                // Complete one short request at a time so slow peers cannot fill an unbounded queue.
                if (!isLocal(socket.getInetAddress())) continue;
                socket.setSoTimeout(1500);
                JSONObject request = read(socket, MAX_REQUEST);
                write(socket, handler.apply(request), MAX_RESPONSE);
            } catch (Exception ignored) {
                // A dropped or malformed request must leave the host available for the next peer.
            }
        }
    }

    static JSONObject exchange(String address, JSONObject request, SocketFactory sockets) throws Exception {
        if (!address.matches("(?:[0-9]{1,3}\\.){3}[0-9]{1,3}")) throw new IOException("Invalid local address.");
        InetAddress destination = InetAddress.getByName(address);
        if (!isLocal(destination)) throw new IOException("Host must be on the local network.");
        try (Socket socket = sockets.createSocket()) {
            socket.connect(new InetSocketAddress(destination, PORT), 1300);
            socket.setSoTimeout(2200);
            write(socket, request, MAX_REQUEST);
            return read(socket, MAX_RESPONSE);
        }
    }

    private static boolean isLocal(InetAddress address) {
        return address instanceof Inet4Address && (address.isSiteLocalAddress() || address.isLoopbackAddress());
    }

    private static JSONObject read(Socket socket, int maximum) throws Exception {
        DataInputStream input = new DataInputStream(socket.getInputStream());
        int size = input.readInt();
        if (size <= 0 || size > maximum) throw new IOException("Invalid message size.");
        byte[] bytes = new byte[size];
        input.readFully(bytes);
        return new JSONObject(new String(bytes, StandardCharsets.UTF_8));
    }

    private static void write(Socket socket, JSONObject message, int maximum) throws IOException {
        byte[] bytes = message.toString().getBytes(StandardCharsets.UTF_8);
        if (bytes.length == 0 || bytes.length > maximum) throw new IOException("Invalid message size.");
        DataOutputStream output = new DataOutputStream(socket.getOutputStream());
        output.writeInt(bytes.length);
        output.write(bytes);
        output.flush();
    }

    static List<String> addresses() {
        List<String> result = new ArrayList<>();
        try {
            for (NetworkInterface network : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!network.isUp() || network.isLoopback()) continue;
                for (InetAddress address : Collections.list(network.getInetAddresses())) {
                    if (address instanceof Inet4Address && address.isSiteLocalAddress()) {
                        result.add(address.getHostAddress());
                    }
                }
            }
        } catch (IOException ignored) {
            // An interface can disappear while switching Wi-Fi networks.
        }
        return result;
    }

    @Override
    public void close() {
        try {
            server.close();
        } catch (IOException ignored) {
            // Closing an already stopped listener needs no recovery.
        }
    }
}
