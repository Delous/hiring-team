package ru.team.hiring;

import com.sun.net.httpserver.HttpServer;
import ru.team.hiring.db.Database;
import ru.team.hiring.http.HiringHttpServer;
import ru.team.hiring.service.HiringServiceImpl;

import java.net.InetSocketAddress;

public class Main {

    public static void main(String[] args) throws Exception {

        if (args.length > 1 || (args.length == 1 && !args[0].equals("--seed-demo") && !args[0].equals("--help"))) {
            throw new IllegalArgumentException("Usage: java -jar hiring-team-1.0.0-SNAPSHOT.jar [--seed-demo | --help]");
        }
        if (args.length == 1 && args[0].equals("--help")) {
            System.out.println("Run without arguments to start the API; --seed-demo loads C1/C2, V1/V2, K1/K2/K3 into an empty database and exits.");
            System.out.println("Configuration: DB_URL, DB_USER, DB_PASSWORD, SERVER_HOST (default 127.0.0.1), SERVER_PORT (default 8080).");
            return;
        }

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
            if (args.length == 1) {
                try (db) {
                    db.seedDemoData();
                    System.out.println("Demo data loaded: C1/C2, V1/V2, K1/K2/K3");
                }
                return;
            }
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
                    new InetSocketAddress(System.getenv().getOrDefault("SERVER_HOST", "127.0.0.1"), port),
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
