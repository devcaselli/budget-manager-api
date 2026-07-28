package br.com.casellisoftware.budgetmanager.rest.installment;

import br.com.casellisoftware.budgetmanager.application.installment.boundary.InstallmentExportRow;

import java.math.BigDecimal;
import java.time.format.DateTimeFormatter;
import java.util.List;

final class InstallmentCsvExporter {

    private static final String HEADER = "Name,Total Amount,Installment Count,Installment Value,Purchase Date,Last Installment Date,Credit Card,Notes,Status";

    private static final DateTimeFormatter LAST_INSTALLMENT_DATE_FORMATTER = DateTimeFormatter.ofPattern("MM/yyyy");

    private InstallmentCsvExporter() {
    }

    static String export(List<InstallmentExportRow> rows) {
        StringBuilder csv = new StringBuilder(HEADER).append('\n');
        rows.forEach(row -> csv
                .append(field(row.description())).append(',')
                .append(field(row.originalValue())).append(',')
                .append(row.installmentNumber()).append(',')
                .append(field(row.installmentValue())).append(',')
                .append(field(row.purchaseDate())).append(',')
                .append(field(row.lastInstallmentDate().format(LAST_INSTALLMENT_DATE_FORMATTER))).append(',')
                .append(field(row.creditCardName())).append(',')
                .append(field(row.details())).append(',')
                .append(field(row.status()))
                .append('\n'));
        return csv.toString();
    }

    private static String field(Object value) {
        if (value == null) {
            return "";
        }
        if (value instanceof BigDecimal decimal) {
            return decimal.toPlainString();
        }

        String text = value.toString();
        if (text.contains(",") || text.contains("\"") || text.contains("\n") || text.contains("\r")) {
            return "\"" + text.replace("\"", "\"\"") + "\"";
        }
        return text;
    }
}
