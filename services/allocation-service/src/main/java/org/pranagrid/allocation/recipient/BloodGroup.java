package org.pranagrid.allocation.recipient;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

import java.util.Arrays;

public enum BloodGroup {
    O_NEG("O-"),
    O_POS("O+"),
    A_NEG("A-"),
    A_POS("A+"),
    B_NEG("B-"),
    B_POS("B+"),
    AB_NEG("AB-"),
    AB_POS("AB+");

    private final String label;

    BloodGroup(String label) {
        this.label = label;
    }

    @JsonValue
    public String getLabel() {
        return label;
    }

    @JsonCreator
    public static BloodGroup fromLabel(String value) {
        if (value == null) {
            return null;
        }
        String norm = value.trim().toUpperCase();
        return Arrays.stream(values())
                .filter(bg -> bg.label.equals(norm) || bg.name().equals(norm))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unsupported blood group: " + value));
    }
}
