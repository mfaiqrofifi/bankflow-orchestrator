package com.mfaiq.bankflow.account.config;

import com.mfaiq.bankflow.account.grpc.AccountGrpcService;
import io.grpc.Server;
import io.grpc.protobuf.services.HealthStatusManager;
import io.grpc.netty.shaded.io.grpc.netty.NettyServerBuilder;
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
    Server grpcServer(@Value("${grpc.server.port:9091}") int port,
                      AccountGrpcService accountGrpcService,
                      HealthStatusManager healthStatusManager) {
        return NettyServerBuilder.forPort(port)
                .addService(accountGrpcService)
                .addService(healthStatusManager.getHealthService())
                .build();
    }

    @Bean
    GrpcServerLifecycle grpcServerLifecycle(Server grpcServer,
                                            HealthStatusManager healthStatusManager) {
        return new GrpcServerLifecycle(grpcServer, healthStatusManager);
    }
}
