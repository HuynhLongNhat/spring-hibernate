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
 * DAO class for handling MSTCUSTOMER operations using Hibernate.
 * Supports checking existence, insert, update, and bulk import.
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
     * Check if a customer exists and is not deleted.
     *
     * @param customerId customer ID
     * @return true if exists, false otherwise
     */
    public boolean checkCustomerExists(int customerId) {
        Session session = sessionFactory.getCurrentSession();
        Criteria crit = session.createCriteria(T002Entity.class)
                .add(Restrictions.eq("customerId", customerId))
                .add(Restrictions.isNull("deleteYmd"));

        return crit.uniqueResult() != null;
    }

    /**
     * Import a list of customers: insert new or update existing.
     * 
     * @param customers list of entities
     * @param psnCd operator personal code
     * @return map with inserted and updated indexes
     */
    public Map<String, List<Integer>> importCustomerData(List<T002Entity> customers, Integer psnCd) throws SQLException {
        Map<String, List<Integer>> resultMap = new HashMap<>();
        List<Integer> insertedIndexes = new ArrayList<>();
        List<Integer> updatedIndexes = new ArrayList<>();

        Session session = sessionFactory.getCurrentSession();

        for (int i = 0; i < customers.size(); i++) {
            T002Entity customer = customers.get(i);
            Timestamp now = new Timestamp(System.currentTimeMillis());

            if (customer.getCustomerId() == null || customer.getCustomerId() == 0) {
                // New customer
                customer.setCustomerId(getNextCustomerId(session));
                customer.setInsertYmd(now);
                customer.setInsertPsnCd(psnCd);
                customer.setUpdateYmd(now);
                customer.setUpdatePsnCd(psnCd);

                session.save(customer);
                insertedIndexes.add(i + 1);

            } else {
                // Check if update is needed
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

    private T002Entity getCustomerById(Session session, int customerId) {
        Criteria crit = session.createCriteria(T002Entity.class)
                .add(Restrictions.eq("customerId", customerId))
                .add(Restrictions.isNull("deleteYmd"));

        return (T002Entity) crit.uniqueResult();
    }

    /**
     * Compare existing vs new customer to decide if update is required.
     */
    private boolean isUpdateNeeded(T002Entity oldC, T002Entity newC) {
        return !Objects.equals(oldC.getCustomerName(), newC.getCustomerName()) ||
               !Objects.equals(oldC.getSex(), newC.getSex()) ||
               !Objects.equals(oldC.getBirthday(), newC.getBirthday()) ||
               !Objects.equals(oldC.getEmail(), newC.getEmail()) ||
               !Objects.equals(oldC.getAddress(), newC.getAddress());
    }

    /**
     * Get next customer ID from sequence.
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
}
