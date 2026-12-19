package com.tangnurse.ai.qa.retriever;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;

/** 测试用极简 ES HTTP 桩，覆盖建索引 / _count / _bulk / _refresh / _search */
public final class MockEsServer implements AutoCloseable {

    public static final String EMPTY_HITS = "{\"hits\":{\"hits\":[]}}";

    public record Request(String method, String path, String body) {
    }

    private final HttpServer server;
    private final int port;
    private final List<Request> requests = new CopyOnWriteArrayList<>();
    private volatile boolean indexExists = false;
    private volatile long count = 0;
    private volatile int searchStatus = 200;
    private volatile Function<String, String> searchResponder = body -> EMPTY_HITS;

    public MockEsServer() {
        try {
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            port = server.getAddress().getPort();
            server.createContext("/", this::handle);
            server.start();
        } catch (IOException e) {
            throw new IllegalStateException("启动 Mock ES 失败", e);
        }
    }

    public String url() {
        return "http://127.0.0.1:" + port;
    }

    public List<Request> requests() {
        return requests;
    }

    public void setIndexExists(boolean exists) {
        this.indexExists = exists;
    }

    public void setCount(long count) {
        this.count = count;
    }

    public void setSearchStatus(int status) {
        this.searchStatus = status;
    }

    public void setSearchResponder(Function<String, String> responder) {
        this.searchResponder = responder;
    }

    private void handle(HttpExchange exchange) throws IOException {
        String method = exchange.getRequestMethod();
        String path = exchange.getRequestURI().getPath();
        String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        requests.add(new Request(method, path, body));
        int status = 200;
        String response = "{}";
        try {
            if ("HEAD".equals(method)) {
                status = indexExists ? 200 : 404;
                response = "";
            } else if ("PUT".equals(method) && path.matches("/[^/]+")) {
                indexExists = true;
                response = "{\"acknowledged\":true}";
            } else if (path.endsWith("/_count")) {
                response = "{\"count\":" + count + "}";
            } else if (path.endsWith("/_search")) {
                status = searchStatus;
                response = searchStatus == 200 ? searchResponder.apply(body) : "{\"error\":\"mock failure\"}";
            } else if (path.equals("/_bulk")) {
                response = "{\"errors\":false,\"items\":[]}";
            } else if (path.endsWith("/_refresh")) {
                response = "{\"_shards\":{\"total\":1,\"successful\":1,\"failed\":0}}";
            }
        } catch (Exception e) {
            status = 500;
            response = "{\"error\":\"" + e.getClass().getSimpleName() + "\"}";
        }
        byte[] bytes = response.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length == 0 ? -1 : bytes.length);
        if (bytes.length > 0) {
            exchange.getResponseBody().write(bytes);
        }
        exchange.close();
    }

    @Override
    public void close() {
        server.stop(0);
    }
}
