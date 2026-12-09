package com.moonligh.caseanalysis.domain.caseanalysis.model;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import lombok.Data;

@Data
public class NormalizedOrganize {
    private List<String> plaintiffs = new ArrayList<>();
    private List<String> defendants = new ArrayList<>();
    private List<String> thirdParties = new ArrayList<>();
    private String causeName;
    private String causeCode;
    private String causeFullPath;
    private List<FactBullet> factBullets = new ArrayList<>();
    private List<ClaimBullet> claimBullets = new ArrayList<>();
    private List<Map<String, Object>> conflicts = new ArrayList<>(); // {topic, bulletIds}
    private int omittedCount;
}
