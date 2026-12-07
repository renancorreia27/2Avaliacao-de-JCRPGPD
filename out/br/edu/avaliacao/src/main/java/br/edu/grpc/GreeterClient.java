package br.edu.grpc;

import io.grpc.ManagedChannel;
import io.grpc.ManagedChannelBuilder;

/** Cliente gRPC que chama remotamente o método SayHello. */
public final class GreeterClient {
    public static void main(String[] args) {
        String name = args.length > 0 ? String.join(" ", args) : "mundo";
        ManagedChannel channel = ManagedChannelBuilder
                .forAddress("localhost", 50051)
                .usePlaintext() // Somente para demonstração local; em produção, usar TLS.
                .build();
        try {
            GreeterGrpc.GreeterBlockingStub stub = GreeterGrpc.newBlockingStub(channel);
            HelloReply reply = stub.sayHello(HelloRequest.newBuilder().setName(name).build());
            System.out.println("Resposta: " + reply.getMessage());
        } finally {
            channel.shutdownNow();
        }
    }
}
