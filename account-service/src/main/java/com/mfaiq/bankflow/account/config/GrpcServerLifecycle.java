package com.mfaiq.bankflow.account.config;

import com.mfaiq.bankflow.proto.account.v1.AccountServiceGrpc;
import io.grpc.Server;
import io.grpc.health.v1.HealthCheckResponse.ServingStatus;
import io.grpc.protobuf.services.HealthStatusManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;

import java.io.IOException;
import java.util.concurrent.TimeUnit;

public class GrpcServerLifecycle implements SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(GrpcServerLifecycle.class);
    private static final long SHUTDOWN_TIMEOUT_SECONDS = 5;

    private final Server server;
    private final HealthStatusManager healthStatusManager;
    private volatile boolean running;

    public GrpcServerLifecycle(Server server, HealthStatusManager healthStatusManager) {
        this.server = server;
        this.healthStatusManager = healthStatusManager;
    }

    @Override
    public synchronized void start() {
        if (running) {
            return;
        }
        try {
            server.start();
        } catch (IOException exception) {
            throw new IllegalStateException("Unable to start Account Service gRPC server", exception);
        }
        running = true;
        healthStatusManager.setStatus("", ServingStatus.SERVING);
        healthStatusManager.setStatus(AccountServiceGrpc.SERVICE_NAME, ServingStatus.SERVING);
        log.info("Account Service gRPC server started on port {}", server.getPort());

        Thread.ofPlatform()
                .daemon(true)
                .name("account-grpc-termination")
                .start(this::awaitTermination);
    }

    private void awaitTermination() {
        try {
            server.awaitTermination();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
    }

    @Override
    public synchronized void stop() {
        if (!running) {
            return;
        }
        healthStatusManager.enterTerminalState();
        server.shutdown();
        try {
            if (!server.awaitTermination(SHUTDOWN_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                server.shutdownNow();
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            server.shutdownNow();
        } finally {
            running = false;
            log.info("Account Service gRPC server stopped");
        }
    }

    @Override
    public void stop(Runnable callback) {
        stop();
        callback.run();
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    @Override
    public boolean isAutoStartup() {
        return true;
    }

    @Override
    public int getPhase() {
        return Integer.MAX_VALUE;
    }
}
