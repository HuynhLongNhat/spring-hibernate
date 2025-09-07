package service;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.apache.struts.action.ActionMessage;
import org.apache.struts.action.ActionMessages;
import org.apache.struts.upload.FormFile;

import common.Constants;
import dao.T004Dao;
import dto.T002Dto;
import entities.T002Entity;
import utils.Helper;

/**
 * Service class for handling customer import functionality (T004).
 * Responsibilities:
 *  - Read CSV file
 *  - Validate data line by line
 *  - Map DTO → Entity
 *  - Insert or update valid customers in database
 *  - Return success or error messages
 */
public class T004Service {

    /** DAO instance for DB operations */
    private T004Dao t004Dao;

    public void setT004Dao(T004Dao t004Dao) {
        this.t004Dao = t004Dao;
    }

    /**
     * Imports customer data from uploaded CSV file.
     *
     * @param uploadFile      Uploaded CSV file
     * @param psnCd           Logged-in user's person code
     * @param successMessages ActionMessages to store success messages
     * @return ActionMessages containing errors if any
     * @throws Exception if reading file or database operations fail
     */
    public ActionMessages importFile(FormFile uploadFile, Integer psnCd, ActionMessages successMessages) throws Exception {
        ActionMessages errors = new ActionMessages();
        List<T002Entity> validEntities = new ArrayList<>();

        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(uploadFile.getInputStream(), "UTF-8"))) {
            processCsvFile(reader, errors, validEntities, psnCd);
        }

        if (!errors.isEmpty()) {
            return errors;
        }

        handleImportResults(successMessages, validEntities, psnCd);
        return errors;
    }

    /**
     * Reads CSV file and validates line by line.
     */
    private void processCsvFile(BufferedReader reader, ActionMessages errors,
                                List<T002Entity> validEntities, Integer psnCd) throws Exception {
        String line;
        int lineNumber = 0;

        while ((line = reader.readLine()) != null) {
            lineNumber++;
            if (lineNumber == 1 || line.trim().isEmpty()) continue; // Skip header & empty lines

            String[] values = parseCsvLine(line);
            String customerIdStr = values[0].trim();
            String customerName  = values[1].trim();
            String sex           = values[2].trim();
            String birthday      = values[3].trim().replaceFirst("^=", "");
            String email         = values[4].trim();
            String address       = values[5].trim();

            ActionMessages lineErrors = validateCustomerData(
                    customerIdStr, customerName, sex, birthday, email, address, lineNumber
            );

            if (lineErrors.isEmpty()) {
                T002Dto dto = new T002Dto();
                dto.setCustomerID(customerIdStr.isEmpty() ? 0 : Integer.parseInt(customerIdStr));
                dto.setCustomerName(customerName);
                dto.setSex(sex);
                dto.setBirthday(birthday);
                dto.setEmail(email);
                dto.setAddress(address);

                validEntities.add(mapDtoToEntity(dto, psnCd));
            } else {
                errors.add(lineErrors);
            }
        }
    }

    /**
     * Insert/update DB and add success messages.
     */
    private void handleImportResults(ActionMessages messages, List<T002Entity> validEntities, Integer psncd) throws Exception {
        Map<String, List<Integer>> result = t004Dao.importCustomerData(validEntities, psncd);

        List<Integer> insertedLines = result.getOrDefault("inserted", new ArrayList<>());
        List<Integer> updatedLines  = result.getOrDefault("updated", new ArrayList<>());

        messages.add(ActionMessages.GLOBAL_MESSAGE, new ActionMessage(Constants.SUCCESS_IMPORT_COMPLETED));
        messages.add(ActionMessages.GLOBAL_MESSAGE,
                new ActionMessage(Constants.SUCCESS_IMPORT_INSERTED,
                        insertedLines.isEmpty() ? "None" : joinIntegers(insertedLines)));
        messages.add(ActionMessages.GLOBAL_MESSAGE,
                new ActionMessage(Constants.SUCCESS_IMPORT_UPDATED,
                        updatedLines.isEmpty() ? "None" : joinIntegers(updatedLines)));
    }

    /** Convert DTO → Entity */
    private T002Entity mapDtoToEntity(T002Dto dto, Integer psnCd) {
        Timestamp now = getCurrentTimestamp();
        T002Entity entity = new T002Entity();
        entity.setCustomerId(dto.getCustomerID() == 0 ? null : dto.getCustomerID());
        entity.setCustomerName(dto.getCustomerName());
        entity.setSex(dto.getSex());
        entity.setBirthday(dto.getBirthday());
        entity.setEmail(dto.getEmail());
        entity.setAddress(dto.getAddress());
        entity.setInsertYmd(now);
        entity.setInsertPsnCd(psnCd);
        entity.setUpdateYmd(now);
        entity.setUpdatePsnCd(psnCd);
        return entity;
    }

    /** Helper to get current timestamp */
    private Timestamp getCurrentTimestamp() {
        return new Timestamp(System.currentTimeMillis());
    }

    /** Parse CSV line → array of fields */
    private String[] parseCsvLine(String line) {
        List<String> result = new ArrayList<>();
        boolean inQuotes = false;
        StringBuilder current = new StringBuilder();

        for (char c : line.toCharArray()) {
            if (c == '"') {
                inQuotes = !inQuotes;
            } else if (c == ',' && !inQuotes) {
                result.add(current.toString());
                current = new StringBuilder();
            } else {
                current.append(c);
            }
        }
        result.add(current.toString());
        return result.toArray(new String[0]);
    }

    /** Validate customer data fields */
    private ActionMessages validateCustomerData(String customerIdStr, String customerName, String sex,
                                                String birthday, String email, String address,
                                                int lineNumber) throws SQLException {
        ActionMessages errors = new ActionMessages();
        validateCustomerId(customerIdStr, lineNumber, errors);
        validateCustomerName(customerName, lineNumber, errors);
        validateSex(sex, lineNumber, errors);
        validateBirthday(birthday, lineNumber, errors);
        validateEmail(email, lineNumber, errors);
        validateAddress(address, lineNumber, errors);
        return errors;
    }

    private void validateCustomerId(String customerIdStr, int lineNumber, ActionMessages errors) throws SQLException {
        if (!customerIdStr.isEmpty()) {
            int customerId = Integer.parseInt(customerIdStr);
            if (!t004Dao.checkCustomerExists(customerId)) {
                errors.add(Constants.GLOBAL,
                        new ActionMessage(Constants.ERROR_IMPORT_CUSTOMER_ID_NOT_EXIST, lineNumber, customerIdStr));
            }
        }
    }

    private void validateCustomerName(String customerName, int lineNumber, ActionMessages errors) {
        if (customerName.isEmpty()) {
            errors.add(Constants.GLOBAL, new ActionMessage(Constants.ERROR_IMPORT_CUSTOMER_NAME_EMPTY, lineNumber));
        } else if (customerName.length() > Constants.MAX_CUSTOMER_NAME_LENGTH) {
            errors.add(Constants.GLOBAL,
                    new ActionMessage(Constants.ERROR_IMPORT_CUSTOMER_NAME_TOO_LONG,
                            lineNumber, Constants.MAX_CUSTOMER_NAME_LENGTH));
        }
    }

    private void validateSex(String sex, int lineNumber, ActionMessages errors) {
        if (!sex.equalsIgnoreCase(Constants.MALE) && !sex.equalsIgnoreCase(Constants.FEMALE)) {
            errors.add(Constants.GLOBAL, new ActionMessage(Constants.ERROR_IMPORT_SEX_INVALID, lineNumber, sex));
        }
    }

    private void validateBirthday(String birthday, int lineNumber, ActionMessages errors) {
        if (!Helper.isValidDate(birthday)) {
            errors.add(Constants.GLOBAL,
                    new ActionMessage(Constants.ERROR_IMPORT_BIRTHDAY_INVALID, lineNumber, birthday));
        }
    }

    private void validateEmail(String email, int lineNumber, ActionMessages errors) {
        if (!Helper.isValidEmail(email)) {
            errors.add(Constants.GLOBAL,
                    new ActionMessage(Constants.ERROR_IMPORT_EMAIL_INVALID, lineNumber, email));
        }
    }

    private void validateAddress(String address, int lineNumber, ActionMessages errors) {
        if (address.length() > Constants.MAX_ADDRESS_LENGTH) {
            errors.add(Constants.GLOBAL,
                    new ActionMessage(Constants.ERROR_IMPORT_ADDRESS_TOO_LONG,
                            lineNumber, Constants.MAX_ADDRESS_LENGTH));
        }
    }

    /** Join list of integers → comma separated string */
    private String joinIntegers(List<Integer> list) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < list.size(); i++) {
            sb.append(list.get(i));
            if (i < list.size() - 1) sb.append(", ");
        }
        return sb.toString();
    }
}
