package com.camerarental.service;

import com.camerarental.exception.InvalidUserInputException;
import com.camerarental.model.User;
import java.security.GeneralSecurityException;
import java.sql.SQLException;

/** User account operations used by the servlet layer. */
public interface UserOperations {
    void register(String fullName, String username, String password)
            throws InvalidUserInputException, SQLException, GeneralSecurityException;

    User authenticate(String username, String password, String requestedRole)
            throws InvalidUserInputException, SQLException, GeneralSecurityException;
}
