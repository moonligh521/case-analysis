package com.moonligh.caseanalysis.domain.caseanalysis.res;

import java.util.ArrayList;
import java.util.List;
import lombok.Data;

/**
 * 案情分析会话列表响应。
 */
@Data
public class SessionListRes {

    /** 会话列表 */
    private List<SessionListItem> items = new ArrayList<>();

    /** 总条数 */
    private long total;
}
