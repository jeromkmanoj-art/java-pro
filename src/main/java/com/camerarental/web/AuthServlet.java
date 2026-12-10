package com.camerarental.web;

import com.camerarental.exception.InvalidUserInputException;
import com.camerarental.model.User;
import com.camerarental.server.Main;
import com.camerarental.service.JdbcUserOperations;
import com.camerarental.service.UserOperations;
import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.security.GeneralSecurityException;
import java.sql.SQLException;

@WebServlet(urlPatterns = {"/api/register", "/api/login"})
public class AuthServlet extends HttpServlet {
    private final UserOperations users = new JdbcUserOperations();

    /** GET shows a small browser form; credentials are only submitted by POST. */
    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        response.setContentType("text/html");
        response.setCharacterEncoding("UTF-8");
        if ("/api/register".equals(request.getServletPath())) {
            response.getWriter().write("<!doctype html><html><head><meta charset='utf-8'><title>Create account</title></head><body>"
                    + "<h1>Create account</h1><form method='post'><label>Full name <input name='fullName' required minlength='2'></label><br>"
                    + "<label>Username <input name='username' required minlength='3'></label><br>"
                    + "<label>Password <input type='password' name='password' required minlength='6'></label><br>"
                    + "<button type='submit'>Register</button></form><p><a href='login'>Sign in</a></p></body></html>");
        } else {
            response.getWriter().write("<!doctype html><html><head><meta charset='utf-8'><title>Camera Rental Sign In</title></head>"
                    + "<body><h1>Camera Rental</h1><form method='post'>"
                    + "<label>Username <input name='username' required minlength='3'></label><br>"
                    + "<label>Password <input type='password' name='password' required minlength='6'></label><br>"
                    + "<label>Role <select name='role'><option>USER</option><option>ADMIN</option></select></label><br>"
                    + "<button type='submit'>Sign in</button></form><p><a href='register'>Create account</a></p></body></html>");
        }
    }

    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        request.setCharacterEncoding("UTF-8");
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        try {
            if ("/api/register".equals(request.getServletPath())) {
                users.register(request.getParameter("fullName"), request.getParameter("username"), request.getParameter("password"));
                json(response, 200, "Registration successful. Please sign in.");
            } else {
                User user = users.authenticate(request.getParameter("username"), request.getParameter("password"), request.getParameter("role"));
                HttpSession session = request.getSession(true);
                session.setAttribute("userId", user.getId());
                session.setAttribute("username", user.getUsername());
                session.setAttribute("fullName", user.getFullName());
                session.setAttribute("role", user.getRole());
                String apiToken = Main.bindSession(user.getId(), user.getUsername(), user.getFullName(), user.getRole());
                response.addHeader("Set-Cookie", "SESSION_ID=" + apiToken + "; Path=/; HttpOnly; SameSite=Lax");
                response.setStatus(200);
                response.getWriter().write("{\"status\":\"success\",\"message\":\"Login successful.\",\"user\":{\"username\":\""
                        + escapeJson(user.getUsername()) + "\",\"fullName\":\"" + escapeJson(user.getFullName())
                        + "\",\"role\":\"" + escapeJson(user.getRole()) + "\"}}");
            }
        } catch (InvalidUserInputException e) {
            json(response, 400, e.getMessage());
        } catch (SQLException | GeneralSecurityException e) {
            log("Authentication/database error", e);
            json(response, 500, "Server or database error.");
        }
    }

    private void json(HttpServletResponse response, int status, String message) throws IOException {
        response.setStatus(status);
        response.getWriter().write("{\"status\":\"" + (status < 400 ? "success" : "error")
                + "\",\"message\":\"" + escapeJson(message) + "\"}");
    }

    private String escapeJson(String value) {
        return value.replace("\\", "\\\\").replace("\"", "\\\"")
                .replace("\r", "\\r").replace("\n", "\\n");
    }
}
