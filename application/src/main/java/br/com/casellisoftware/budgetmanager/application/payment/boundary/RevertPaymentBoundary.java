package br.com.casellisoftware.budgetmanager.application.payment.boundary;

public interface RevertPaymentBoundary {

    PaymentOutput execute(String paymentId, String ownerId);
}
