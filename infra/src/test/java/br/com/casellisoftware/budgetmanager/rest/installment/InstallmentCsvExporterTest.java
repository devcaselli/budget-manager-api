package br.com.casellisoftware.budgetmanager.rest.installment;

import br.com.casellisoftware.budgetmanager.application.installment.boundary.InstallmentExportRow;
import br.com.casellisoftware.budgetmanager.application.installment.boundary.InstallmentExportStatus;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class InstallmentCsvExporterTest {

    private static final String HEADER =
            "Name,Total Amount,Installment Count,Installment Value,Purchase Date,Last Installment Date,Credit Card,Notes,Status";

    @Test
    void export_emitsHeaderWithNineColumnsInClosedOrder() {
        String csv = InstallmentCsvExporter.export(List.of(row()));

        String headerLine = csv.split("\n", 2)[0];
        assertThat(headerLine).isEqualTo(HEADER);
        assertThat(headerLine.split(",", -1)).hasSize(9);
    }

    @Test
    void export_emptyList_returnsOnlyHeaderLine() {
        String csv = InstallmentCsvExporter.export(List.of());

        assertThat(csv).isEqualTo(HEADER + "\n");
    }

    @Test
    void export_fieldsWithComma_areQuotedAndEscaped() {
        InstallmentExportRow row = row("Groceries, Market", "some, notes");

        String csv = InstallmentCsvExporter.export(List.of(row));

        String dataLine = csv.split("\n")[1];
        assertThat(dataLine).contains("\"Groceries, Market\"");
        assertThat(dataLine).contains("\"some, notes\"");
        assertThat(splitCsvLine(dataLine)).hasSize(9);
    }

    @Test
    void export_fieldsWithDoubleQuote_areEscapedWithDoubling() {
        InstallmentExportRow row = row("TV 55\" Samsung", "warranty \"extended\"");

        String csv = InstallmentCsvExporter.export(List.of(row));

        String dataLine = csv.split("\n")[1];
        assertThat(dataLine).contains("\"TV 55\"\" Samsung\"");
        assertThat(dataLine).contains("\"warranty \"\"extended\"\"\"");
        assertThat(splitCsvLine(dataLine)).hasSize(9);
    }

    @Test
    void export_fieldsWithNewline_areQuoted() {
        InstallmentExportRow row = row("Furniture", "line1\nline2");

        String csv = InstallmentCsvExporter.export(List.of(row));

        String dataPortion = csv.substring(csv.indexOf('\n') + 1);
        assertThat(dataPortion).contains("\"line1\nline2\"");
    }

    @Test
    void export_nullDetails_rendersEmptyCellNotNullString() {
        InstallmentExportRow row = new InstallmentExportRow(
                "Notebook",
                new BigDecimal("3000.00"),
                1,
                new BigDecimal("3000.00"),
                LocalDate.of(2026, 1, 15),
                YearMonth.of(2026, 1),
                "Nubank",
                null,
                InstallmentExportStatus.PENDING
        );

        String csv = InstallmentCsvExporter.export(List.of(row));

        String[] fields = splitCsvLine(csv.split("\n")[1]);
        assertThat(fields[7]).isEmpty();
        assertThat(fields[7]).doesNotContain("null");
    }

    @Test
    void export_nullCreditCardName_rendersEmptyCell() {
        InstallmentExportRow row = new InstallmentExportRow(
                "Notebook",
                new BigDecimal("3000.00"),
                1,
                new BigDecimal("3000.00"),
                LocalDate.of(2026, 1, 15),
                YearMonth.of(2026, 1),
                null,
                "some note",
                InstallmentExportStatus.PENDING
        );

        String csv = InstallmentCsvExporter.export(List.of(row));

        String[] fields = splitCsvLine(csv.split("\n")[1]);
        assertThat(fields[6]).isEmpty();
    }

    @Test
    void export_bigDecimalValues_usePlainStringNoScientificNotationNoThousandsSeparator() {
        InstallmentExportRow row = new InstallmentExportRow(
                "Sofa",
                new BigDecimal("12345.67"),
                3,
                new BigDecimal("4115.223333"),
                LocalDate.of(2026, 2, 1),
                YearMonth.of(2026, 4),
                "Itau",
                "notes",
                InstallmentExportStatus.DONE
        );

        String csv = InstallmentCsvExporter.export(List.of(row));

        String[] fields = splitCsvLine(csv.split("\n")[1]);
        assertThat(fields[1]).isEqualTo("12345.67");
        assertThat(fields[3]).isEqualTo("4115.223333");
    }

    @Test
    void export_lastInstallmentDate_isFormattedAsMonthSlashYear() {
        InstallmentExportRow row = row(YearMonth.of(2027, 3));

        String csv = InstallmentCsvExporter.export(List.of(row));

        String[] fields = splitCsvLine(csv.split("\n")[1]);
        assertThat(fields[5]).isEqualTo("03/2027");
    }

    @Test
    void export_purchaseDate_keepsIsoFormat() {
        InstallmentExportRow row = new InstallmentExportRow(
                "Notebook",
                new BigDecimal("3000.00"),
                1,
                new BigDecimal("3000.00"),
                LocalDate.of(2026, 1, 15),
                YearMonth.of(2026, 1),
                "Nubank",
                "notes",
                InstallmentExportStatus.PENDING
        );

        String csv = InstallmentCsvExporter.export(List.of(row));

        String[] fields = splitCsvLine(csv.split("\n")[1]);
        assertThat(fields[4]).isEqualTo("2026-01-15");
    }

    @Test
    void export_statusDone_rendersLiteralDone() {
        InstallmentExportRow row = row(InstallmentExportStatus.DONE);

        String csv = InstallmentCsvExporter.export(List.of(row));

        String[] fields = splitCsvLine(csv.split("\n")[1]);
        assertThat(fields[8]).isEqualTo("DONE");
    }

    @Test
    void export_statusPending_rendersLiteralPending() {
        InstallmentExportRow row = row(InstallmentExportStatus.PENDING);

        String csv = InstallmentCsvExporter.export(List.of(row));

        String[] fields = splitCsvLine(csv.split("\n")[1]);
        assertThat(fields[8]).isEqualTo("PENDING");
    }

    private static InstallmentExportRow row() {
        return row("Notebook", "some notes");
    }

    private static InstallmentExportRow row(String description, String details) {
        return new InstallmentExportRow(
                description,
                new BigDecimal("3000.00"),
                1,
                new BigDecimal("3000.00"),
                LocalDate.of(2026, 1, 15),
                YearMonth.of(2026, 1),
                "Nubank",
                details,
                InstallmentExportStatus.PENDING
        );
    }

    private static InstallmentExportRow row(YearMonth lastInstallmentDate) {
        return new InstallmentExportRow(
                "Notebook",
                new BigDecimal("3000.00"),
                1,
                new BigDecimal("3000.00"),
                LocalDate.of(2026, 1, 15),
                lastInstallmentDate,
                "Nubank",
                "notes",
                InstallmentExportStatus.PENDING
        );
    }

    private static InstallmentExportRow row(InstallmentExportStatus status) {
        return new InstallmentExportRow(
                "Notebook",
                new BigDecimal("3000.00"),
                1,
                new BigDecimal("3000.00"),
                LocalDate.of(2026, 1, 15),
                YearMonth.of(2026, 1),
                "Nubank",
                "notes",
                status
        );
    }

    /**
     * Minimal RFC4180-ish splitter for test assertions only: splits on commas
     * that are not inside a quoted field. Not a general CSV parser.
     */
    private static String[] splitCsvLine(String line) {
        List<String> fields = new java.util.ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inQuotes = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < line.length() && line.charAt(i + 1) == '"') {
                        current.append('"');
                        i++;
                    } else {
                        inQuotes = false;
                    }
                } else {
                    current.append(c);
                }
            } else {
                if (c == '"') {
                    inQuotes = true;
                } else if (c == ',') {
                    fields.add(current.toString());
                    current.setLength(0);
                } else {
                    current.append(c);
                }
            }
        }
        fields.add(current.toString());
        return fields.toArray(new String[0]);
    }
}
