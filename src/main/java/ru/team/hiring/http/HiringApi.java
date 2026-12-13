package ru.team.hiring.http;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.EnumNamingStrategies;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import ru.team.hiring.contracts.command.*;
import ru.team.hiring.contracts.error.*;
import ru.team.hiring.contracts.model.Actor;
import ru.team.hiring.contracts.model.Role;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class HiringApi implements HttpHandler {
    private static final JsonMapper JSON = JsonMapper.builder()
            .addModule(new JavaTimeModule())
            .enumNamingStrategy(EnumNamingStrategies.SNAKE_CASE)
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS,
                    DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY,
                    DeserializationFeature.FAIL_ON_NUMBERS_FOR_ENUMS,
                    DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
            .build();

    @FunctionalInterface
    private interface Action {
        Object run(Actor actor, MatchResult path, HttpExchange exchange) throws IOException;
    }

    private record Route(String method, Pattern path, int status, Action action) {}
    private final List<Route> routes = new ArrayList<>();

    HiringApi(HiringService service) {
        bodyRoute("POST", "/vacancies", 201, (a, p, e) -> service.createVacancy(a, body(e, CreateVacancyCommand.class)));
        route("GET", "/vacancies", 200, (a, p) -> service.listVacancies(a));
        route("GET", "/vacancies/{id}", 200, (a, p) -> service.getVacancy(a, p.group(1)));
        route("GET", "/vacancies/{id}/matches", 200, (a, p) -> service.getMatches(a, p.group(1)));
        route("GET", "/vacancies/{id}/applications", 200, (a, p) -> service.listApplicationsForVacancy(a, p.group(1)));
        route("GET", "/vacancies/{id}/applications/export", 200, (a, p) -> service.exportApplicationsCsv(a, p.group(1)));
        route("POST", "/vacancies/{id}/close", 200, (a, p) -> service.closeVacancy(a, p.group(1)));
        bodyRoute("POST", "/candidates", 201, (a, p, e) -> service.createCandidate(a, body(e, CreateCandidateCommand.class)));
        route("GET", "/candidates/{id}", 200, (a, p) -> service.getCandidate(a, p.group(1)));
        bodyRoute("POST", "/applications", 201, (a, p, e) -> service.proposeCandidate(a, body(e, ProposeCandidateCommand.class)));
        bodyRoute("POST", "/applications/{id}/decision", 200, (a, p, e) -> service.decideApplication(a, p.group(1), body(e, DecideApplicationCommand.class)));
        route("POST", "/applications/{id}/confirm-offer", 200, (a, p) -> service.confirmOffer(a, p.group(1)));
        route("POST", "/applications/{id}/start", 200, (a, p) -> service.markStarted(a, p.group(1)));
        route("GET", "/applications/{id}/history", 200, (a, p) -> service.getApplicationHistory(a, p.group(1)));
        route("GET", "/applications/{id}/checklist", 200, (a, p) -> service.getChecklist(a, p.group(1)));
        bodyRoute("PUT", "/applications/{id}/checklist/{itemId}", 200, (a, p, e) ->
                service.updateChecklistItem(a, p.group(1), p.group(2), body(e, MarkChecklistItemCommand.class)));
        route("GET", "/analytics", 200, (a, p) -> service.getAnalytics(a));
        route("GET", "/analytics/vacancies", 200, (a, p) -> service.getApplicationCountsByVacancy(a));
    }

    private void route(String method, String path, int status, BiFunction<Actor, MatchResult, Object> action) {
        bodyRoute(method, path, status, (actor, params, exchange) -> {
            if (exchange.getRequestBody().read() != -1) throw new InvalidInputException("Expected an empty request body");
            return action.apply(actor, params);
        });
    }

    private void bodyRoute(String method, String path, int status, Action action) {
        String pattern = "/api" + path.replace("{id}", "([^/]+)").replace("{itemId}", "([^/]+)");
        routes.add(new Route(method, Pattern.compile(pattern), status, action));
    }

    @Override
    public void handle(HttpExchange exchange) throws IOException {
        try (exchange) {
            try {
                dispatch(exchange);
            } catch (InvalidInputException error) {
                error(exchange, 400, error.getMessage());
            } catch (AccessDeniedException error) {
                error(exchange, 403, error.getMessage());
            } catch (NotFoundException error) {
                error(exchange, 404, error.getMessage());
            } catch (ConflictException error) {
                error(exchange, 409, error.getMessage());
            } catch (RuntimeException error) {
                System.getLogger(HiringApi.class.getName()).log(System.Logger.Level.ERROR, "Request failed", error);
                error(exchange, 500, "Internal server error");
            }
        }
    }

    private void dispatch(HttpExchange exchange) throws IOException {
        List<String> allowed = new ArrayList<>();
        for (Route route : routes) {
            Matcher path = route.path.matcher(exchange.getRequestURI().getPath());
            if (!path.matches()) continue;
            allowed.add(route.method);
            if (!route.method.equals(exchange.getRequestMethod())) continue;

            Object result = route.action.run(actor(exchange), path, exchange);
            if (result instanceof String csv) {
                exchange.getResponseHeaders().set("Content-Disposition", "attachment; filename=\"applications.csv\"");
                send(exchange, route.status, "text/csv", csv.getBytes(StandardCharsets.UTF_8));
            } else {
                send(exchange, route.status, "application/json", JSON.writeValueAsBytes(result));
            }
            return;
        }
        if (allowed.isEmpty()) throw new NotFoundException("Unknown API route");
        exchange.getResponseHeaders().set("Allow", String.join(", ", allowed));
        error(exchange, HttpURLConnection.HTTP_BAD_METHOD, "Method not allowed");
    }

    private static Actor actor(HttpExchange exchange) {
        String role = header(exchange, "X-Role");
        return switch (role) {
            case "recruiter" -> new Actor(Role.RECRUITER, null);
            case "company" -> new Actor(Role.COMPANY, header(exchange, "X-Company-Id"));
            default -> throw new InvalidInputException("X-Role must be recruiter or company");
        };
    }

    private static String header(HttpExchange exchange, String name) {
        List<String> values = exchange.getRequestHeaders().get(name);
        if (values == null || values.size() != 1 || values.get(0).isBlank())
            throw new InvalidInputException("Expected one non-empty " + name + " header");
        return values.get(0).trim();
    }

    private static <T> T body(HttpExchange exchange, Class<T> command) throws IOException {
        try {
            JsonNode object = JSON.readTree(exchange.getRequestBody());
            if (object == null || !object.isObject()) throw new InvalidInputException("Expected a JSON object");
            for (var field : command.getRecordComponents()) {
                JsonNode value = object.path(field.getName());
                if (field.getName().equals("reason") && (value.isMissingNode() || value.isNull())) continue;
                Class<?> type = field.getType();
                boolean valid;
                if (type == int.class) valid = value.isIntegralNumber() && value.canConvertToInt();
                else if (type == boolean.class) valid = value.isBoolean();
                else if (type == java.math.BigDecimal.class) valid = value.isNumber();
                else valid = value.isTextual();
                if (!valid) throw new InvalidInputException("Missing or invalid field: " + field.getName());
            }
            return JSON.treeToValue(object, command);
        } catch (JsonProcessingException error) {
            throw new InvalidInputException("Invalid JSON: " + error.getOriginalMessage());
        }
    }

    private static void error(HttpExchange exchange, int status, String message) throws IOException {
        send(exchange, status, "application/json", JSON.writeValueAsBytes(Map.of("error",
                message == null ? "Request failed" : message)));
    }

    private static void send(HttpExchange exchange, int status, String type, byte[] bytes) throws IOException {
        exchange.getResponseHeaders().set("Content-Type", type + "; charset=utf-8");
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
    }
}
