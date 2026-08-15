package br.com.casellisoftware.budgetmanager.application.auth.boundary;

public record ResetPasswordInput(String plaintextToken, String newPassword) {
}
