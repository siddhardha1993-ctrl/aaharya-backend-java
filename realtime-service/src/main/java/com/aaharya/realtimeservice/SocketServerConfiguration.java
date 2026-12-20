package com.aaharya.realtimeservice;

import com.corundumstudio.socketio.Configuration;
import com.corundumstudio.socketio.SocketIOServer;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;

@org.springframework.context.annotation.Configuration
class SocketServerConfiguration {
    @Bean ObjectMapper eventObjectMapper() { return new ObjectMapper(); }

    @Bean SocketIOServer socketIOServer(@Value("${socketio.host:0.0.0.0}") String host,
                                        @Value("${socketio.port:8092}") int port) {
        var config=new Configuration();
        config.setHostname(host);
        config.setPort(port);
        config.setOrigin("*");
        var server=new SocketIOServer(config);
        server.addEventListener("joinSeller",String.class,(client,sellerId,ack) -> {
            if (sellerId!=null && sellerId.matches("[a-fA-F0-9]{24}")) client.joinRoom("seller_"+sellerId);
        });
        return server;
    }
}

@Component
class SocketServerLifecycle implements SmartLifecycle {
    private final SocketIOServer server;
    private volatile boolean running;
    SocketServerLifecycle(SocketIOServer server) { this.server=server; }
    @Override public void start() { if (!running) { server.start(); running=true; } }
    @Override public void stop() { if (running) { server.stop(); running=false; } }
    @Override public boolean isRunning() { return running; }
    @Override public int getPhase() { return 0; }
}
