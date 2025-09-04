package com.smartgrocery.backend.dto;

public class AuthResponse {

    private String message;
    private String token;
    private boolean success;
    private String error;
    private String firstName;
    private String lastName;
    private String email;

    // Constructors
    public AuthResponse() {}

    public AuthResponse(String message, boolean success) {
        this.message = message;
        this.success = success;
    }

    public AuthResponse(String message, String token, boolean success) {
        this.message = message;
        this.token = token;
        this.success = success;
    }

    public AuthResponse(String message, String token, boolean success, String firstName, String lastName, String email) {
        this.message = message;
        this.token = token;
        this.success = success;
        this.firstName = firstName;
        this.lastName = lastName;
        this.email = email;
    }

    public static AuthResponse error(String error) {
        AuthResponse response = new AuthResponse();
        response.setError(error);
        response.setSuccess(false);
        return response;
    }

    // Getters and Setters
    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }

    public String getToken() {
        return token;
    }

    public void setToken(String token) {
        this.token = token;
    }

    public boolean isSuccess() {
        return success;
    }

    public void setSuccess(boolean success) {
        this.success = success;
    }

    public String getError() {
        return error;
    }

    public void setError(String error) {
        this.error = error;
    }

    public String getFirstName() {
        return firstName;
    }

    public void setFirstName(String firstName) {
        this.firstName = firstName;
    }

    public String getLastName() {
        return lastName;
    }

    public void setLastName(String lastName) {
        this.lastName = lastName;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }
} 