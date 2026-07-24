package br.com.casellisoftware.budgetmanager.application.creditcard.boundary;

import br.com.casellisoftware.budgetmanager.application.shared.AuthenticatedUser;

import java.util.List;

public record CreditCardInput(String name, String ownerId, List<String> labels) {

    public CreditCardInput(String name) {
        this(name, AuthenticatedUser.LEGACY_OWNER_ID, null);
    }

    public CreditCardInput(String name, String ownerId) {
        this(name, ownerId, null);
    }

    public CreditCardInput withOwnerId(String ownerId) {
        return new CreditCardInput(name, ownerId, labels);
    }
}
