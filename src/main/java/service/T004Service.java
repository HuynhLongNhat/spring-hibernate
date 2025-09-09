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
 * <p>
 * Responsibilities:
 * <ul>
 *   <li>Read CSV file line by line</li>
 *   <li>Validate customer data</li>
 *   <li>Map DTO objects to Entity</li>
 *   <li>Insert or update valid customers in the database</li>
 *   <li>Return success or error messages</li>
 * </ul>
 */
public class T004Service {

    /** DAO instance for DB operations */
    private T004Dao t004Dao;

    /**
     * Sets the DAO instance for database operations.
     *
     * @param t004Dao DAO for customer operations
     */
    public void setT004Dao(T004Dao t004Dao) {
        this.t004Dao = t004Dao;
    }

    /**
     * Imports customer data from the uploaded CSV file.
     *
     * @param uploadFile      uploaded CSV file
     * @param psnCd           logged-in user's person code
     * @param successMessages container for success messages
     * @return error messages if validation fails, otherwise empty
     * @throws Exception if file reading or DB operations fail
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
     * Processes CSV file: reads line by line, validates data, and collects valid entities.
     *
     * @param reader        buffered CSV reader
     * @param errors        container for error messages
     * @param validEntities list of valid customer entities
     * @param psnCd         logged-in user's person code
     * @throws Exception if validation or parsing fails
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
     * Handles database insert/update and adds success messages.
     *
     * @param messages      container for success messages
     * @param validEntities list of valid customer entities
     * @param psnCd         logged-in user's person code
     * @throws Exception if database operations fail
     */
    private void handleImportResults(ActionMessages messages, List<T002Entity> validEntities, Integer psnCd) throws Exception {
        Map<String, List<Integer>> result = t004Dao.importCustomerData(validEntities, psnCd);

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

    /**
     * Maps a DTO object to an Entity object with audit fields.
     *
     * @param dto   customer DTO
     * @param psnCd logged-in user's person code
     * @return mapped Entity object
     */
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

    /**
     * Returns current system timestamp.
     *
     * @return current timestamp
     */
    private Timestamp getCurrentTimestamp() {
        return new Timestamp(System.currentTimeMillis());
    }

    /**
     * Parses a CSV line into an array of string fields.
     * Handles quoted values containing commas.
     *
     * @param line raw CSV line
     * @return array of parsed field values
     */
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

    /**
     * Validates all customer fields from a CSV line.
     *
     * @param customerIdStr customer ID string
     * @param customerName  customer name
     * @param sex           sex (male/female)
     * @param birthday      birthday (YYYY/MM/DD)
     * @param email         email address
     * @param address       customer address
     * @param lineNumber    line number in CSV file
     * @return error messages if invalid, empty if valid
     * @throws SQLException if DB validation fails
     */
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

    /**
     * Validates customer ID existence.
     *
     * @param customerIdStr customer ID string
     * @param lineNumber    line number in CSV
     * @param errors        error container
     * @throws SQLException if DB query fails
     */
    private void validateCustomerId(String customerIdStr, int lineNumber, ActionMessages errors) throws SQLException {
        if (!customerIdStr.isEmpty()) {
            int customerId = Integer.parseInt(customerIdStr);
            if (!t004Dao.checkCustomerExists(customerId)) {
                errors.add(Constants.GLOBAL,
                        new ActionMessage(Constants.ERROR_IMPORT_CUSTOMER_ID_NOT_EXIST, lineNumber, customerIdStr));
            }
        }
    }

    /**
     * Validates customer name (non-empty, max length).
     *
     * @param customerName customer name
     * @param lineNumber   line number in CSV
     * @param errors       error container
     */
    private void validateCustomerName(String customerName, int lineNumber, ActionMessages errors) {
        if (customerName.isEmpty()) {
            errors.add(Constants.GLOBAL, new ActionMessage(Constants.ERROR_IMPORT_CUSTOMER_NAME_EMPTY, lineNumber));
        } else if (customerName.length() > Constants.MAX_CUSTOMER_NAME_LENGTH) {
            errors.add(Constants.GLOBAL,
                    new ActionMessage(Constants.ERROR_IMPORT_CUSTOMER_NAME_TOO_LONG,
                            lineNumber, Constants.MAX_CUSTOMER_NAME_LENGTH));
        }
    }

    /**
     * Validates sex field (must be Male or Female).
     *
     * @param sex        sex value
     * @param lineNumber line number in CSV
     * @param errors     error container
     */
    private void validateSex(String sex, int lineNumber, ActionMessages errors) {
        if (!sex.equalsIgnoreCase(Constants.MALE) && !sex.equalsIgnoreCase(Constants.FEMALE)) {
            errors.add(Constants.GLOBAL, new ActionMessage(Constants.ERROR_IMPORT_SEX_INVALID, lineNumber, sex));
        }
    }

    /**
     * Validates birthday format.
     *
     * @param birthday   birthday string
     * @param lineNumber line number in CSV
     * @param errors     error container
     */
    private void validateBirthday(String birthday, int lineNumber, ActionMessages errors) {
        if (!Helper.isValidDate(birthday)) {
            errors.add(Constants.GLOBAL,
                    new ActionMessage(Constants.ERROR_IMPORT_BIRTHDAY_INVALID, lineNumber, birthday));
        }
    }

    /**
     * Validates email format.
     *
     * @param email      email string
     * @param lineNumber line number in CSV
     * @param errors     error container
     */
    private void validateEmail(String email, int lineNumber, ActionMessages errors) {
        if (!Helper.isValidEmail(email)) {
            errors.add(Constants.GLOBAL,
                    new ActionMessage(Constants.ERROR_IMPORT_EMAIL_INVALID, lineNumber, email));
        }
    }

    /**
     * Validates address length.
     *
     * @param address    address string
     * @param lineNumber line number in CSV
     * @param errors     error container
     */
    private void validateAddress(String address, int lineNumber, ActionMessages errors) {
        if (address.length() > Constants.MAX_ADDRESS_LENGTH) {
            errors.add(Constants.GLOBAL,
                    new ActionMessage(Constants.ERROR_IMPORT_ADDRESS_TOO_LONG,
                            lineNumber, Constants.MAX_ADDRESS_LENGTH));
        }
    }

    /**
     * Joins a list of integers into a comma-separated string.
     *
     * @param list list of integers
     * @return string representation
     */
    private String joinIntegers(List<Integer> list) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < list.size(); i++) {
            sb.append(list.get(i));
            if (i < list.size() - 1) sb.append(", ");
        }
        return sb.toString();
    }
}
