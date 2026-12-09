package com.moonligh.caseanalysis.domain.document.res;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 案例审判人员（落库子表用）。
 * role：1审判长 / 2审判员 / 3书记员
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class CaseStaff {

    public static final int ROLE_PRESIDING = 1;
    public static final int ROLE_MEMBER = 2;
    public static final int ROLE_CLERK = 3;

    /** 1审判长 / 2审判员 / 3书记员 */
    private Integer role;
    private String name;

    public static CaseStaff of(Integer role, String name) {
        return new CaseStaff(role, name);
    }
}
