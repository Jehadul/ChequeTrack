package com.chequetrack.setup.domain;

public enum PartyType {
    CUSTOMER("Customer"),
    SUPPLIER("Supplier"),
    BOTH("Customer and supplier"),
    // linked to an employee and managed from the Employees pages; can be paid by cheque like a supplier
    EMPLOYEE("Employee");

    private final String label;

    PartyType(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }

    public boolean isCustomer() {
        return this == CUSTOMER || this == BOTH;
    }

    /** Can be paid by an issued cheque. */
    public boolean isSupplier() {
        return this != CUSTOMER;
    }

    /** The types a user picks on the Customers & suppliers form (employees are made from the Employees pages). */
    public static PartyType[] editable() {
        return new PartyType[] {CUSTOMER, SUPPLIER, BOTH};
    }
}
