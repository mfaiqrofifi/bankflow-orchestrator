package com.mfaiq.bankflow.gateway.config;

import io.grpc.ManagedChannel;
import io.grpc.netty.shaded.io.grpc.netty.NettyChannelBuilder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class GrpcClientConfiguration {

    private static final Logger log = LoggerFactory.getLogger(GrpcClientConfiguration.class);

    @Bean(name = "accountGrpcChannel", destroyMethod = "")
    ManagedChannel accountGrpcChannel(
            @Value("${grpc.clients.account.host:localhost}") String host,
            @Value("${grpc.clients.account.port:9091}") int port) {
        log.info("Initializing Account Service gRPC channel to {}:{}", host, port);
        return channel(host, port);
    }

    @Bean(name = "transferGrpcChannel", destroyMethod = "")
    ManagedChannel transferGrpcChannel(
            @Value("${grpc.clients.transfer.host:localhost}") String host,
            @Value("${grpc.clients.transfer.port:9092}") int port) {
        log.info("Initializing Transfer Service gRPC channel to {}:{}", host, port);
        return channel(host, port);
    }

    private static ManagedChannel channel(String host, int port) {
        return NettyChannelBuilder.forAddress(host, port)
                .usePlaintext()
                .disableRetry()
                .build();
    }
}
