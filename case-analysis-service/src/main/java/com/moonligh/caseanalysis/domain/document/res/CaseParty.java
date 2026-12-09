package com.moonligh.caseanalysis.domain.document.res;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 案例当事人（落库子表，一角色一行）。
 * role：1原告 / 2被告 / 3申请执行人 / 4被执行人 / 5法定代表人 / 6代理人 / 7第三人 / 9其他
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class CaseParty {

    public static final int ROLE_PLAINTIFF = 1;
    public static final int ROLE_DEFENDANT = 2;
    public static final int ROLE_APPLICANT = 3;
    public static final int ROLE_EXECUTEE = 4;
    public static final int ROLE_LEGAL_REP = 5;
    public static final int ROLE_AGENT = 6;
    public static final int ROLE_THIRD_PARTY = 7;
    public static final int ROLE_OTHER = 9;

    /** 当事人角色编码（见类注释） */
    private Integer role;
    /** 姓名或名称 */
    private String name;
    /** 地址/律所等补充（可选） */
    private String detail;

    public static CaseParty of(Integer role, String name, String detail) {
        return new CaseParty(role, name, detail);
    }
}
