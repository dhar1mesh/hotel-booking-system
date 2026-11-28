package com.rupeek.hotelbooking.domain.model;

/**
 * Categorizes an owner account. Both single standalone owners and multi-property groups
 * are modeled uniformly through {@link OwnerAccount}.
 */
public enum OwnerType {
    INDIVIDUAL,
    GROUP
}
