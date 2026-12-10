package com.camerarental.web;

import com.sun.net.httpserver.HttpServer;
import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Set;

/** Proxies API requests from Tomcat to the app's existing HTTP handlers. */
@WebServlet(urlPatterns = "/api/*", asyncSupported = false)
public class BackendProxyServlet extends HttpServlet {
    private static final Set<String> HOP_BY_HOP = Set.of(
            "connection", "keep-alive", "proxy-authenticate", "proxy-authorization",
            "te", "trailers", "transfer-encoding", "upgrade", "content-length", "host");

    @Override
    protected void service(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        HttpServer server = (HttpServer) getServletContext().getAttribute(BackendLifecycle.SERVER_ATTRIBUTE);
        if (server == null) {
            response.sendError(HttpServletResponse.SC_SERVICE_UNAVAILABLE, "Rental API is not running.");
            return;
        }

        String path = "/api" + (request.getPathInfo() == null ? "" : request.getPathInfo());
        String query = request.getQueryString();
        URL target = new URL("http://127.0.0.1:" + server.getAddress().getPort() + path
                + (query == null ? "" : "?" + query));
        HttpURLConnection backend = (HttpURLConnection) target.openConnection();
        backend.setRequestMethod(request.getMethod());
        backend.setConnectTimeout(5000);
        backend.setReadTimeout(30000);

        String contentType = request.getContentType();
        if (contentType != null) backend.setRequestProperty("Content-Type", contentType);
        String cookie = request.getHeader("Cookie");
        if (cookie != null) backend.setRequestProperty("Cookie", cookie);
        if (request.getMethod().equals("POST") || request.getMethod().equals("PUT") || request.getMethod().equals("PATCH")) {
            backend.setDoOutput(true);
            try (InputStream input = request.getInputStream(); OutputStream output = backend.getOutputStream()) {
                input.transferTo(output);
            }
        }

        try {
            int status = backend.getResponseCode();
            response.setStatus(status);
            backend.getHeaderFields().forEach((name, values) -> {
                if (name == null || HOP_BY_HOP.contains(name.toLowerCase(Locale.ROOT))) return;
                for (String value : values) response.addHeader(name, value);
            });
            InputStream body = status >= 400 ? backend.getErrorStream() : backend.getInputStream();
            if (body != null) {
                try (body; OutputStream output = response.getOutputStream()) { body.transferTo(output); }
            }
        } finally {
            backend.disconnect();
        }
    }
}
