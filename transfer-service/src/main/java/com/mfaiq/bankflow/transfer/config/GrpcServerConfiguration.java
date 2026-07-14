package com.mfaiq.bankflow.transfer.config;

import com.mfaiq.bankflow.transfer.grpc.TransferGrpcService;
import io.grpc.Server;
import io.grpc.netty.shaded.io.grpc.netty.NettyServerBuilder;
import io.grpc.protobuf.services.HealthStatusManager;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class GrpcServerConfiguration {

    @Bean
    HealthStatusManager grpcHealthStatusManager() {
        return new HealthStatusManager();
    }

    @Bean
    Server grpcServer(@Value("${grpc.server.port:9092}") int port,
                      TransferGrpcService transferGrpcService,
                      HealthStatusManager healthStatusManager) {
        return NettyServerBuilder.forPort(port)
                .addService(transferGrpcService)
                .addService(healthStatusManager.getHealthService())
                .build();
    }

    @Bean
    GrpcServerLifecycle grpcServerLifecycle(Server grpcServer,
                                            HealthStatusManager healthStatusManager) {
        return new GrpcServerLifecycle(grpcServer, healthStatusManager);
    }
}
