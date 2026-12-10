package com.camerarental.exception;

/** Raised when registration or login fields are invalid. */
public class InvalidUserInputException extends Exception {
    public InvalidUserInputException(String message) {
        super(message);
    }
}
