package ru.team.hiring.http;

import com.sun.net.httpserver.HttpServer;
import ru.team.hiring.contracts.command.HiringService;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.Objects;

/** Unstarted server. The composition root supplies the service and controls the lifecycle. */
public final class HiringHttpServer {
    private HiringHttpServer() {}

    public static HttpServer create(InetSocketAddress address, HiringService service) throws IOException {
        HiringApi api = new HiringApi(Objects.requireNonNull(service));
        HttpServer server = HttpServer.create(address, 0);
        server.createContext("/", api);
        return server;
    }
}
