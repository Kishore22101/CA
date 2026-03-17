package com.ca.web;

import com.ca.common.util.ConfigLoader;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Properties;

public class LocalWebServer {
    public static void main(String[] args) throws IOException {
        Properties properties = ConfigLoader.load();
        String socketHost = properties.getProperty("server.host", "127.0.0.1");
        String socketPort = properties.getProperty("server.port", "5555");

        HttpServer httpServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 8080), 0);
        httpServer.createContext("/", exchange -> {
            if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
                sendResponse(exchange, 405, "Method Not Allowed", "text/plain; charset=utf-8");
                return;
            }
            String html = """
                <!doctype html>
                <html lang=\"en\">
                <head>
                  <meta charset=\"utf-8\" />
                  <meta name=\"viewport\" content=\"width=device-width, initial-scale=1\" />
                  <title>Chat Application</title>
                  <style>
                    body { font-family: Segoe UI, Arial, sans-serif; margin: 0; background: #f6f8fb; color: #1e293b; }
                    .wrap { max-width: 760px; margin: 56px auto; padding: 24px; }
                    .card { background: #ffffff; border: 1px solid #dbe2ea; border-radius: 14px; padding: 22px; box-shadow: 0 10px 30px rgba(15, 23, 42, 0.06); }
                    h1 { margin-top: 0; }
                    code { background: #eef2f7; padding: 2px 6px; border-radius: 6px; }
                  </style>
                </head>
                <body>
                  <div class=\"wrap\">
                    <div class=\"card\">
                      <h1>Chat Application Is Running</h1>
                      <p>The desktop chat backend is available at <code>%s:%s</code>.</p>
                      <p>Open the JavaFX desktop client to chat in real time.</p>
                      <p>Health check: <a href=\"/health\">/health</a></p>
                    </div>
                  </div>
                </body>
                </html>
                """.formatted(socketHost, socketPort);
            sendResponse(exchange, 200, html, "text/html; charset=utf-8");
        });

        httpServer.createContext("/health", exchange -> {
            if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
                sendResponse(exchange, 405, "Method Not Allowed", "text/plain; charset=utf-8");
                return;
            }
            sendResponse(exchange, 200, "OK", "text/plain; charset=utf-8");
        });

        httpServer.start();
        System.out.println("HTTP server listening on http://localhost:8080");
    }

    private static void sendResponse(HttpExchange exchange, int status, String body, String contentType) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", contentType);
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream outputStream = exchange.getResponseBody()) {
            outputStream.write(bytes);
        }
    }
}
