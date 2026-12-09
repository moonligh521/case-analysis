package com.moonligh.caseanalysis.domain.caseanalysis.model;

import lombok.Data;

@Data
public class ClaimBullet {
    private String id;    // C01...
    private String text;
    private String side;  // plaintiff / defendant / third
}
