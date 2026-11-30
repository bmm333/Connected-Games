package com.connectedgames.tournament.infrastructure;

import java.io.Closeable;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.MqttException;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.images.builder.Transferable;

final class Broker {

    static final String TOPIC = "platform/matches/completed";

    private final GenericContainer<?> container = new GenericContainer<>("eclipse-mosquitto:2.0.22")
            .withExposedPorts(1883)
            .withCopyToContainer(Transferable.of("listener 1883\nallow_anonymous true\n"),
                    "/mosquitto/config/mosquitto.conf");
    private final int proxyPort;
    private final List<Closeable> open = new CopyOnWriteArrayList<>();

    private Broker() {
        container.start();
        try (ServerSocket probe = new ServerSocket(0)) {
            proxyPort = probe.getLocalPort();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    static Broker start() {
        return new Broker();
    }

    String serviceUrl() {
        return "tcp://localhost:" + proxyPort;
    }

    synchronized void connect() {
        if (!open.isEmpty()) {
            return;
        }
        try {
            ServerSocket server = new ServerSocket();
            server.setReuseAddress(true);
            server.bind(new InetSocketAddress("localhost", proxyPort));
            open.add(server);
            Thread.ofVirtual().start(() -> accept(server));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    synchronized void disconnect() {
        open.forEach(Broker::close);
        open.clear();
    }

    private void accept(ServerSocket server) {
        while (!server.isClosed()) {
            try {
                Socket service = server.accept();
                Socket broker = new Socket(container.getHost(), container.getMappedPort(1883));
                open.add(service);
                open.add(broker);
                Thread.ofVirtual().start(() -> pipe(service, broker));
                Thread.ofVirtual().start(() -> pipe(broker, service));
            } catch (IOException e) {
                return;
            }
        }
    }

    private static void pipe(Socket from, Socket to) {
        try {
            from.getInputStream().transferTo(to.getOutputStream());
        } catch (IOException e) {
            close(from);
        } finally {
            close(from);
            close(to);
        }
    }

    private static void close(Closeable closeable) {
        try {
            closeable.close();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    void publish(String payload) {
        try {
            MqttClient client = new MqttClient(
                    "tcp://" + container.getHost() + ":" + container.getMappedPort(1883),
                    "test-" + UUID.randomUUID().toString().substring(0, 12), new MemoryPersistence());
            client.connect();
            client.publish(TOPIC, payload.getBytes(StandardCharsets.UTF_8), 1, false);
            client.disconnect();
            client.close();
        } catch (MqttException e) {
            throw new IllegalStateException(e);
        }
    }
}
