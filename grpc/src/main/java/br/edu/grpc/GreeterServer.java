package br.edu.grpc;

import io.grpc.Server;
import io.grpc.ServerBuilder;
import io.grpc.stub.StreamObserver;

/** Servidor gRPC que implementa o serviço Greeter. */
public final class GreeterServer {
    private static final int PORT = 50051;

    public static void main(String[] args) throws Exception {
        Server server = ServerBuilder.forPort(PORT)
                .addService(new GreeterService())
                .build()
                .start();
        System.out.println("Servidor gRPC iniciado na porta " + PORT);
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            System.out.println("Encerrando servidor gRPC...");
            server.shutdown();
        }));
        server.awaitTermination();
    }

    private static final class GreeterService extends GreeterGrpc.GreeterImplBase {
        @Override
        public void sayHello(HelloRequest request, StreamObserver<HelloReply> responseObserver) {
            String name = request.getName().isBlank() ? "visitante" : request.getName();
            HelloReply response = HelloReply.newBuilder()
                    .setMessage("Olá, " + name + "! Resposta enviada pelo servidor gRPC.")
                    .build();
            responseObserver.onNext(response);
            responseObserver.onCompleted();
        }
    }
}
