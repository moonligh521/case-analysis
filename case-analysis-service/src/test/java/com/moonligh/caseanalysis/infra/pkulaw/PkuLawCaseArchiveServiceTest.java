package com.moonligh.caseanalysis.infra.pkulaw;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.moonligh.caseanalysis.domain.document.res.CaseParty;
import com.moonligh.caseanalysis.domain.document.res.CaseStaff;
import com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem;
import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.PreparedStatementCreator;
import org.springframework.jdbc.core.ResultSetExtractor;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class PkuLawCaseArchiveServiceTest {

    @Mock
    private JdbcTemplate jdbc;

    @Test
    void normalizeCaseNoStripsSpaces() {
        assertEquals("(2026)新民申2308号", PkuLawCaseArchiveService.normalizeCaseNo("（2026） 新民申2308 号"));
        assertEquals("(2016)苏0591民初11621号", PkuLawCaseArchiveService.normalizeCaseNo("(2016)苏0591民初11621"));
    }

    @Test
    void parseDecisionDate() {
        Date d = PkuLawCaseArchiveService.parseDecisionDate("2026.07.13");
        assertEquals(Date.valueOf("2026-07-13"), d);
    }

    @Test
    void parseCourtRegionXinjiangHigh() {
        var r = PkuLawCaseArchiveService.parseCourtRegion("新疆维吾尔自治区高级人民法院");
        assertEquals("高院", r.courtLevel());
        assertEquals("新疆维吾尔自治区", r.province());
    }

    @Test
    void skipsWhenCaseAlreadyExists() {
        PkuLawCaseArchiveService svc = newService();
        when(jdbc.query(eq("SELECT 1 FROM legal_pku_case_doc WHERE case_no=? LIMIT 1"),
                any(ResultSetExtractor.class), eq("(2020)晋0105民初5010号")))
                .thenReturn(1);

        DocumentPanelItem hit = DocumentPanelItem.referenceCase(
                "上某与山西四建集团有限公司买卖合同纠纷一审民事判决书",
                "(2020)晋0105民初5010号",
                "本院查明：原告上某向本院提出诉讼请求",
                null);
        hit.setUrl("https://www.pkulaw.com/pfnl/demo.html?way=mcp");

        assertFalse(svc.archiveOne(hit));
        verify(jdbc, never()).update(any(PreparedStatementCreator.class), any(KeyHolder.class));
    }

    @Test
    void insertsMasterChildrenAndSourceUrl() throws Exception {
        PkuLawCaseArchiveService svc = newService();
        when(jdbc.query(eq("SELECT 1 FROM legal_pku_case_doc WHERE case_no=? LIMIT 1"),
                any(ResultSetExtractor.class), eq("(2026)内0302民初4592号")))
                .thenReturn(null);
        when(jdbc.update(any(PreparedStatementCreator.class), any(KeyHolder.class))).thenAnswer(inv -> {
            KeyHolder kh = inv.getArgument(1);
            kh.getKeyList().add(Map.of("GENERATED_KEY", 99L));
            return 1;
        });
        when(jdbc.update(contains("legal_pku_case_judge"), any(), any(), any(), any())).thenReturn(1);
        when(jdbc.update(contains("legal_pku_case_law"), any(), any(), any(), any(), any())).thenReturn(1);
        when(jdbc.update(contains("legal_pku_case_party"), any(), any(), any(), any(), any())).thenReturn(1);

        DocumentPanelItem hit = DocumentPanelItem.referenceCase(
                "某公司买卖合同纠纷一审裁定书", "(2026)内0302民初4592号", "概述", null);
        hit.setCourt("乌海市海勃湾区人民法院");
        hit.setCauseName("买卖合同纠纷");
        hit.setUrl("https://www.pkulaw.com/pfnl/demo.html?way=mcp");
        hit.setStaff(List.of(
                CaseStaff.of(CaseStaff.ROLE_PRESIDING, "赵雪"),
                CaseStaff.of(CaseStaff.ROLE_MEMBER, "李某")));
        hit.setCitedLawItems(List.of("《中华人民共和国民事诉讼法》第一百四十八条"));
        hit.setParties(List.of(CaseParty.of(CaseParty.ROLE_PLAINTIFF, "某公司", null)));

        assertTrue(svc.archiveOne(hit));

        ArgumentCaptor<PreparedStatementCreator> psc = ArgumentCaptor.forClass(PreparedStatementCreator.class);
        verify(jdbc).update(psc.capture(), any(KeyHolder.class));
        Connection con = mock(Connection.class);
        PreparedStatement ps = mock(PreparedStatement.class);
        when(con.prepareStatement(anyString(), eq(Statement.RETURN_GENERATED_KEYS))).thenReturn(ps);
        psc.getValue().createPreparedStatement(con);
        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(con).prepareStatement(sql.capture(), eq(Statement.RETURN_GENERATED_KEYS));
        assertTrue(sql.getValue().contains("case_no"));
        verify(ps, atLeastOnce()).setString(anyInt(), eq("(2026)内0302民初4592号"));
        verify(ps, atLeastOnce()).setString(anyInt(), eq("乌海市海勃湾区人民法院"));

        verify(jdbc, times(2)).update(contains("legal_pku_case_judge"), any(), any(), any(), any());
        verify(jdbc).update(contains("legal_pku_case_law"), any(), any(), any(), any(), any());
        verify(jdbc).update(contains("legal_pku_case_party"), any(), any(), any(), any(), any());
    }

    @Test
    void skipsBlankCaseNo() {
        assertFalse(newService().archiveOne(DocumentPanelItem.referenceCase("无案号", null, "x", null)));
        verify(jdbc, never()).update(any(PreparedStatementCreator.class), any(KeyHolder.class));
    }

    private PkuLawCaseArchiveService newService() {
        PkuLawCaseArchiveService svc = new PkuLawCaseArchiveService(true, "jdbc:h2:mem:x", "u", "p");
        ReflectionTestUtils.setField(svc, "jdbc", jdbc);
        ReflectionTestUtils.setField(svc, "enabled", true);
        return svc;
    }
}
