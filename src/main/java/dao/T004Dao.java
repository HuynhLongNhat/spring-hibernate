package dao;

import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.*;

import org.hibernate.Criteria;
import org.hibernate.Session;
import org.hibernate.SessionFactory;
import org.hibernate.criterion.Restrictions;

import entities.T002Entity;

/**
 * DAO class for handling {@code MSTCUSTOMER} operations using Hibernate.
 * <p>
 * Responsibilities:
 * <ul>
 *   <li>Check if customer exists</li>
 *   <li>Insert new customer</li>
 *   <li>Update existing customer</li>
 *   <li>Bulk import customers with insert/update</li>
 * </ul>
 */
public class T004Dao {

    /** Hibernate SessionFactory, injected by Spring. */
    private SessionFactory sessionFactory;

    /**
     * Setter for injecting {@link SessionFactory}.
     *
     * @param sessionFactory Hibernate SessionFactory
     */
    public void setSessionFactory(SessionFactory sessionFactory) {
        this.sessionFactory = sessionFactory;
    }

    /**
     * Checks if a customer exists (and not marked as deleted).
     *
     * @param customerId customer ID
     * @return {@code true} if exists, {@code false} otherwise
     */
    public boolean checkCustomerExists(int customerId) {
        Session session = sessionFactory.getCurrentSession();
        Criteria crit = session.createCriteria(T002Entity.class)
                .add(Restrictions.eq("customerId", customerId))
                .add(Restrictions.isNull("deleteYmd"));

        return crit.uniqueResult() != null;
    }

    /**
     * Bulk import of customers. Inserts new ones and updates existing if changed.
     *
     * @param customers list of customer entities
     * @param psnCd     operator personal code
     * @return result map with inserted and updated line indexes
     * @throws SQLException if sequence retrieval or DB access fails
     */
    public Map<String, List<Integer>> importCustomerData(List<T002Entity> customers, Integer psnCd) throws SQLException {
        Map<String, List<Integer>> resultMap = new HashMap<>();
        List<Integer> insertedIndexes = new ArrayList<>();
        List<Integer> updatedIndexes = new ArrayList<>();

        Session session = sessionFactory.getCurrentSession();

        for (int i = 0; i < customers.size(); i++) {
            T002Entity customer = customers.get(i);
            Timestamp now = new Timestamp(System.currentTimeMillis());
            customer.setSex(mapSex(customer.getSex()));
            if (customer.getCustomerId() == null || customer.getCustomerId() == 0) {
                // Insert new customer
                customer.setCustomerId(getNextCustomerId(session));
                customer.setInsertYmd(now);
                customer.setInsertPsnCd(psnCd);
                customer.setUpdateYmd(now);
                customer.setUpdatePsnCd(psnCd);

                session.save(customer);
                insertedIndexes.add(i + 1);

            } else {
                // Update existing if changed
                T002Entity existing = getCustomerById(session, customer.getCustomerId());
                if (existing != null && isUpdateNeeded(existing, customer)) {
                    existing.setCustomerName(customer.getCustomerName());
                    existing.setSex(customer.getSex());
                    existing.setBirthday(customer.getBirthday());
                    existing.setEmail(customer.getEmail());
                    existing.setAddress(customer.getAddress());
                    existing.setUpdateYmd(now);
                    existing.setUpdatePsnCd(psnCd);

                    session.update(existing);
                    updatedIndexes.add(i + 1);
                }
            }
        }

        resultMap.put("inserted", insertedIndexes);
        resultMap.put("updated", updatedIndexes);
        return resultMap;
    }

    // ================= Helper Methods =================

    /**
     * Retrieves a customer by ID if not deleted.
     *
     * @param session    current Hibernate session
     * @param customerId customer ID
     * @return customer entity or {@code null} if not found
     */
    private T002Entity getCustomerById(Session session, int customerId) {
        Criteria crit = session.createCriteria(T002Entity.class)
                .add(Restrictions.eq("customerId", customerId))
                .add(Restrictions.isNull("deleteYmd"));

        return (T002Entity) crit.uniqueResult();
    }

    /**
     * Compares two customer records to determine if an update is required.
     *
     * @param oldC existing customer in DB
     * @param newC new customer data
     * @return {@code true} if update is required, otherwise {@code false}
     */
    private boolean isUpdateNeeded(T002Entity oldC, T002Entity newC) {
        return !Objects.equals(oldC.getCustomerName(), newC.getCustomerName()) ||
               !Objects.equals(oldC.getSex(), newC.getSex()) ||
               !Objects.equals(oldC.getBirthday(), newC.getBirthday()) ||
               !Objects.equals(oldC.getEmail(), newC.getEmail()) ||
               !Objects.equals(oldC.getAddress(), newC.getAddress());
    }

    /**
     * Retrieves the next customer ID from sequence {@code SEQ_CUSTOMER_ID}.
     *
     * @param session current Hibernate session
     * @return next sequence value as int
     * @throws SQLException if sequence is invalid or null
     */
    private int getNextCustomerId(Session session) throws SQLException {
        Object seqObj = session.createSQLQuery("SELECT NEXT VALUE FOR SEQ_CUSTOMER_ID").uniqueResult();
        if (seqObj == null) throw new SQLException("SEQ_CUSTOMER_ID returned null");
        if (seqObj instanceof Number) return ((Number) seqObj).intValue();
        try {
            return Integer.parseInt(seqObj.toString());
        } catch (NumberFormatException e) {
            throw new SQLException("Invalid sequence value: " + seqObj, e);
        }
    }
    
    /**
     * Maps sex string to DB value.
     * - "Male"   -> "0"
     * - "Female" -> "1"
     * - otherwise keep original
     *
     * @param sex raw sex value
     * @return mapped sex value for DB
     */
    private String mapSex(String sex) {
        if (sex == null) return null;
        if ("Male".equalsIgnoreCase(sex)) {
            return "0";
        } else if ("Female".equalsIgnoreCase(sex)) {
            return "1";
        }
        return sex;
    }

}
