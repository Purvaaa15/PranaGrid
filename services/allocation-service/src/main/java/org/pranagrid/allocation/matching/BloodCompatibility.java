package org.pranagrid.allocation.matching;

import org.pranagrid.allocation.recipient.BloodGroup;

/**
 * Standard ABO/Rh hard compatibility check (simplified red-cell/solid-organ ABO gate for dev).
 * Note: Real clinical transplant programs also evaluate subtyping (e.g., A2->B), PRA/crossmatch,
 * and organ-specific exceptions per official clinical protocols.
 */
public final class BloodCompatibility {

    private BloodCompatibility() {}

    public static boolean isCompatible(BloodGroup donor, BloodGroup recipient) {
        if (donor == null || recipient == null) {
            return false;
        }
        return switch (donor) {
            case O_NEG -> true;
            case O_POS -> recipient == BloodGroup.O_POS || recipient == BloodGroup.A_POS
                    || recipient == BloodGroup.B_POS || recipient == BloodGroup.AB_POS;
            case A_NEG -> recipient == BloodGroup.A_NEG || recipient == BloodGroup.A_POS
                    || recipient == BloodGroup.AB_NEG || recipient == BloodGroup.AB_POS;
            case A_POS -> recipient == BloodGroup.A_POS || recipient == BloodGroup.AB_POS;
            case B_NEG -> recipient == BloodGroup.B_NEG || recipient == BloodGroup.B_POS
                    || recipient == BloodGroup.AB_NEG || recipient == BloodGroup.AB_POS;
            case B_POS -> recipient == BloodGroup.B_POS || recipient == BloodGroup.AB_POS;
            case AB_NEG -> recipient == BloodGroup.AB_NEG || recipient == BloodGroup.AB_POS;
            case AB_POS -> recipient == BloodGroup.AB_POS;
        };
    }
}
