package com.camerarental.web;

import com.camerarental.server.Main;
import com.sun.net.httpserver.HttpServer;
import jakarta.servlet.ServletContextEvent;
import jakarta.servlet.ServletContextListener;
import jakarta.servlet.annotation.WebListener;

/** Starts and stops the existing rental API with the deployed WAR. */
@WebListener
public class BackendLifecycle implements ServletContextListener {
    static final String SERVER_ATTRIBUTE = BackendLifecycle.class.getName() + ".server";

    @Override
    public void contextInitialized(ServletContextEvent event) {
        try {
            HttpServer server = Main.startApi(0);
            event.getServletContext().setAttribute(SERVER_ATTRIBUTE, server);
        } catch (Exception e) {
            throw new IllegalStateException("Could not start camera rental API", e);
        }
    }

    @Override
    public void contextDestroyed(ServletContextEvent event) {
        Object value = event.getServletContext().getAttribute(SERVER_ATTRIBUTE);
        if (value instanceof HttpServer server) server.stop(1);
    }
}
