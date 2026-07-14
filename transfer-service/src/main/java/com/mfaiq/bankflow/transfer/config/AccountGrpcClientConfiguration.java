package com.mfaiq.bankflow.transfer.config;

import io.grpc.ManagedChannel;
import io.grpc.netty.shaded.io.grpc.netty.NettyChannelBuilder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class AccountGrpcClientConfiguration {

    @Bean(destroyMethod = "shutdown")
    ManagedChannel accountManagedChannel(
            @Value("${account.grpc.host:localhost}") String host,
            @Value("${account.grpc.port:9091}") int port) {
        return NettyChannelBuilder.forAddress(host, port)
                .usePlaintext()
                .disableRetry()
                .build();
    }
}
