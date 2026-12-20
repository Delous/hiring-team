package ru.team.hiring;

import com.sun.net.httpserver.HttpServer;
import ru.team.hiring.db.Database;
import ru.team.hiring.http.HiringHttpServer;
import ru.team.hiring.service.HiringServiceImpl;

import java.net.InetSocketAddress;

public class Main {

    public static void main(String[] args) throws Exception {

        String jdbcUrl = System.getenv().getOrDefault(
                "DB_URL",
                "jdbc:postgresql://localhost:5432/hiring"
        );

        String dbUser = System.getenv().getOrDefault("DB_USER", "hiring");
        String dbPassword = System.getenv().getOrDefault("DB_PASSWORD", "hiring");

        int port = Integer.parseInt(
                System.getenv().getOrDefault("SERVER_PORT", "8080")
        );

        Database db = new Database(jdbcUrl, dbUser, dbPassword);

        try {
            HiringServiceImpl service = new HiringServiceImpl(
                    db.history(),
                    db.applications(),
                    db.candidates(),
                    db.companies(),
                    db.checklist(),
                    db,
                    db.vacancies()
            );

            HttpServer server = HiringHttpServer.create(
                    new InetSocketAddress(port),
                    service
            );

            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                server.stop(1);
                db.close();
            }));

            server.start();

            System.out.println("Hiring API started on port " + port);

        } catch (Exception e) {
            db.close();
            throw e;
        }
    }
}