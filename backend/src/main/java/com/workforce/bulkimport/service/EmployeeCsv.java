package com.workforce.bulkimport.service;

import com.workforce.common.exception.BusinessException;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.util.*;

final class EmployeeCsv {
    static final List<String> COLUMNS = List.of("employeeId", "firstName", "lastName", "email", "dateOfJoining",
            "departmentId", "employmentStatus", "phoneNumber", "address", "managerId", "positionId");
    private static final Set<String> REQUIRED = Set.copyOf(COLUMNS.subList(0, 6));
    private static final int MAX_ROWS = 1000;

    record Row(int number, Map<String, String> values, boolean wrongColumnCount) {}
    private record Record(int line, List<String> fields) {}
    private enum State { START, UNQUOTED, QUOTED, CLOSED }

    private EmployeeCsv() {}

    static List<Row> read(byte[] content) {
        String csv;
        try {
            csv = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(content)).toString();
        } catch (CharacterCodingException ex) {
            throw new BusinessException("The CSV must be encoded as UTF-8");
        }
        if (csv.startsWith("\uFEFF")) {
            csv = csv.substring(1);
        }
        if (csv.indexOf('\0') >= 0) {
            throw new BusinessException("The CSV contains an invalid null character");
        }
        List<Record> records = records(csv.replace("\r\n", "\n").replace('\r', '\n'));
        if (records.size() < 2) {
            throw new BusinessException("The CSV must contain a header and at least one data row");
        }
        List<String> headers = records.get(0).fields().stream().map(field -> field.strip()).toList();
        Set<String> unique = new HashSet<>(headers);
        if (unique.size() != headers.size() || !unique.containsAll(REQUIRED) || !COLUMNS.containsAll(unique)) {
            throw new BusinessException("The CSV headers are missing, duplicated, or unsupported. Use the employee import template");
        }

        List<Row> rows = new ArrayList<>(records.size() - 1);
        for (Record record : records.subList(1, records.size())) {
            Map<String, String> values = new LinkedHashMap<>();
            for (int index = 0; index < Math.min(headers.size(), record.fields().size()); index++) {
                values.put(headers.get(index), record.fields().get(index).strip());
            }
            rows.add(new Row(record.line(), values, record.fields().size() != headers.size()));
        }
        return rows;
    }

    private static List<Record> records(String csv) {
        List<Record> result = new ArrayList<>();
        List<String> fields = new ArrayList<>();
        StringBuilder field = new StringBuilder();
        State state = State.START;
        int line = 1;
        int recordLine = 1;
        for (int index = 0; index <= csv.length(); index++) {
            char ch = index == csv.length() ? '\n' : csv.charAt(index);
            if (state == State.QUOTED) {
                if (ch == '"') {
                    if (index + 1 < csv.length() && csv.charAt(index + 1) == '"') {
                        field.append('"');
                        index++;
                    } else {
                        state = State.CLOSED;
                    }
                } else {
                    field.append(ch);
                    if (ch == '\n') {
                        line++;
                    }
                }
                continue;
            }
            if (ch == ',' || ch == '\n') {
                fields.add(field.toString());
                field.setLength(0);
                state = State.START;
                if (ch == '\n') {
                    if (fields.size() > 1 || !fields.get(0).isBlank()) {
                        result.add(new Record(recordLine, List.copyOf(fields)));
                        if (result.size() > MAX_ROWS + 1) {
                            throw new BusinessException("The CSV exceeds the limit of 1,000 data rows");
                        }
                    }
                    fields.clear();
                    recordLine = ++line;
                }
            } else if (ch == '"' && state == State.START) {
                state = State.QUOTED;
            } else {
                if (ch == '"' || state == State.CLOSED) {
                    throw new BusinessException("Invalid CSV quoting at line " + line);
                }
                field.append(ch);
                state = State.UNQUOTED;
            }
        }
        if (state == State.QUOTED) {
            throw new BusinessException("Unclosed quoted field starting on CSV record at line " + recordLine);
        }
        return result;
    }
}