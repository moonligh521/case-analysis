package com.moonligh.caseanalysis.infra.pkulaw;

import com.moonligh.caseanalysis.domain.document.res.CaseParty;
import com.moonligh.caseanalysis.domain.document.res.CaseStaff;
import com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.extern.log4j.Log4j2;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/**
 * 北大法宝案例异步落库：主表文书 + 子表审判人员/法条/当事人；按案号去重，已存在则跳过。
 */
@Log4j2
@Service
@ConditionalOnProperty(prefix = "legal-ai.pkulaw.case-archive", name = "enabled", havingValue = "true", matchIfMissing = true)
public class PkuLawCaseArchiveService {

    private static final String TABLE_DOC = "legal_pku_case_doc";
    private static final Pattern DATE_DOT = Pattern.compile("(\\d{4})[./-](\\d{1,2})[./-](\\d{1,2})");
    // LAW_SPLIT removed — use LawCitationParser

    private final JdbcTemplate jdbc;
    private final boolean enabled;

    public PkuLawCaseArchiveService(
            @Value("${legal-ai.pkulaw.case-archive.enabled:true}") boolean enabled,
            @Value("${legal-ai.pkulaw.account-db.url:}") String url,
            @Value("${legal-ai.pkulaw.account-db.username:}") String username,
            @Value("${legal-ai.pkulaw.account-db.password:}") String password) {
        this.enabled = enabled && StringUtils.hasText(url);
        if (this.enabled) {
            DriverManagerDataSource ds = new DriverManagerDataSource();
            ds.setDriverClassName("com.mysql.cj.jdbc.Driver");
            ds.setUrl(url);
            ds.setUsername(username);
            ds.setPassword(password);
            this.jdbc = new JdbcTemplate(ds);
            log.info("北大法宝案例落库已启用（主子表，案号去重）");
        } else {
            this.jdbc = null;
            log.info("北大法宝案例落库未启用");
        }
    }

    public void archiveHitsAsync(List<DocumentPanelItem> hits) {
        if (!enabled || jdbc == null || hits == null || hits.isEmpty()) {
            return;
        }
        List<DocumentPanelItem> copy = List.copyOf(hits);
        CompletableFuture.runAsync(() -> {
            int inserted = 0;
            int skipped = 0;
            for (DocumentPanelItem hit : copy) {
                try {
                    if (archiveOne(hit)) {
                        inserted++;
                    } else {
                        skipped++;
                    }
                } catch (Exception e) {
                    log.warn("案例落库失败 caseNo={}: {}", hit == null ? null : hit.getCaseNo(), e.getMessage());
                }
            }
            log.info("案例落库完成 inserted={} skipped={}", inserted, skipped);
        });
    }

    /**
     * @return true 新写入；false 跳过（无案号或已存在）
     */
    boolean archiveOne(DocumentPanelItem hit) {
        if (hit == null || !StringUtils.hasText(hit.getCaseNo())) {
            return false;
        }
        String caseNo = normalizeCaseNo(hit.getCaseNo());
        if (!StringUtils.hasText(caseNo)) {
            return false;
        }
        Integer exists = jdbc.query(
                "SELECT 1 FROM " + TABLE_DOC + " WHERE case_no=? LIMIT 1",
                rs -> rs.next() ? 1 : null,
                caseNo);
        if (exists != null) {
            return false;
        }
        CourtRegion region = parseCourtRegion(hit.getCourt());
        Date decisionDt = parseDecisionDate(hit.getDecisionDate());
        Date issueDt = parseDecisionDate(hit.getIssueDate());
        String overview = firstNonBlank(hit.getCaseOverview(), hit.getSummary());

        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbc.update(con -> {
            PreparedStatement ps = con.prepareStatement(
                    """
                    INSERT INTO %s (
                      case_no, title, court, court_level,
                      region_province, region_city, region_district,
                      cause_name, case_type, procedure_name,
                      doc_type, decision_date, decision_date_dt,
                      issue_date, issue_date_dt,
                      trial_process, plaintiff_claims, defense_viewpoint,
                      case_overview, court_opinion, judgment_result
                    ) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
                    """.formatted(TABLE_DOC),
                    Statement.RETURN_GENERATED_KEYS);
            int i = 1;
            ps.setString(i++, caseNo);
            ps.setString(i++, truncate(hit.getTitle(), 512));
            ps.setString(i++, truncate(hit.getCourt(), 256));
            ps.setString(i++, region.courtLevel());
            ps.setString(i++, region.province());
            ps.setString(i++, region.city());
            ps.setString(i++, region.district());
            ps.setString(i++, truncate(hit.getCauseName(), 128));
            ps.setString(i++, truncate(hit.getCaseType(), 64));
            ps.setString(i++, truncate(hit.getProcedureName(), 64));
            ps.setString(i++, truncate(hit.getDocType(), 64));
            ps.setString(i++, truncate(hit.getDecisionDate(), 32));
            ps.setDate(i++, decisionDt);
            ps.setString(i++, truncate(hit.getIssueDate(), 32));
            ps.setDate(i++, issueDt);
            ps.setString(i++, hit.getTrialProcess());
            ps.setString(i++, hit.getPlaintiffClaims());
            ps.setString(i++, hit.getDefenseViewpoint());
            ps.setString(i++, overview);
            ps.setString(i++, hit.getCourtOpinion());
            ps.setString(i++, hit.getJudgmentResult());
            return ps;
        }, keyHolder);

        Number key = keyHolder.getKey();
        if (key == null) {
            throw new IllegalStateException(TABLE_DOC + " insert 未返回 id");
        }
        long caseId = key.longValue();
        insertStaff(caseId, hit.getStaff());
        insertLaws(caseId, hit.getCitedLawItems());
        insertParties(caseId, hit.getParties());
        return true;
    }

    private void insertParties(long caseId, List<CaseParty> parties) {
        if (parties == null || parties.isEmpty()) {
            return;
        }
        int sort = 0;
        for (CaseParty p : parties) {
            if (p == null) {
                continue;
            }
            if (!StringUtils.hasText(p.getName()) && !StringUtils.hasText(p.getDetail())) {
                continue;
            }
            int role = p.getRole() != null ? p.getRole() : CaseParty.ROLE_OTHER;
            jdbc.update(
                    """
                    INSERT INTO legal_pku_case_party (case_id, role, name, detail, sort_no)
                    VALUES (?,?,?,?,?)
                    """,
                    caseId,
                    role,
                    truncate(p.getName(), 256),
                    truncate(p.getDetail(), 1024),
                    sort++);
        }
    }

    private void insertStaff(long caseId, List<CaseStaff> staff) {
        if (staff == null || staff.isEmpty()) {
            return;
        }
        int sort = 0;
        for (CaseStaff s : staff) {
            if (s == null || !StringUtils.hasText(s.getName())) {
                continue;
            }
            int role = s.getRole() != null ? s.getRole() : CaseStaff.ROLE_MEMBER;
            jdbc.update(
                    "INSERT IGNORE INTO legal_pku_case_judge (case_id, role, name, sort_no) VALUES (?,?,?,?)",
                    caseId,
                    role,
                    truncate(s.getName().trim(), 64),
                    sort++);
        }
    }

    private void insertLaws(long caseId, List<String> laws) {
        if (laws == null || laws.isEmpty()) {
            return;
        }
        int sort = 0;
        for (String raw : laws) {
            if (!StringUtils.hasText(raw)) {
                continue;
            }
            for (LawCitationParser.LawRow row : LawCitationParser.expand(raw)) {
                jdbc.update(
                        """
                        INSERT INTO legal_pku_case_law (case_id, law_text, law_name, article_no, sort_no)
                        VALUES (?,?,?,?,?)
                        """,
                        caseId,
                        truncate(row.lawText(), 512),
                        truncate(row.lawName(), 256),
                        truncate(row.articleNo(), 128),
                        sort++);
            }
        }
    }

    private static String firstNonBlank(String a, String b) {
        return StringUtils.hasText(a) ? a : b;
    }

    static String normalizeCaseNo(String caseNo) {
        if (!StringUtils.hasText(caseNo)) {
            return "";
        }
        String s = caseNo
                .replace('（', '(')
                .replace('）', ')')
                .replace(" ", "")
                .replace("\u3000", "")
                .replace("\t", "")
                .trim();
        if (!s.isEmpty() && !s.endsWith("号")) {
            s = s + "号";
        }
        return s;
    }

    static Date parseDecisionDate(String raw) {
        if (!StringUtils.hasText(raw)) {
            return null;
        }
        String s = raw.trim().replace("年", "-").replace("月", "-").replace("日", "");
        Matcher m = DATE_DOT.matcher(s);
        if (m.find()) {
            try {
                int y = Integer.parseInt(m.group(1));
                int mo = Integer.parseInt(m.group(2));
                int d = Integer.parseInt(m.group(3));
                return Date.valueOf(LocalDate.of(y, mo, d));
            } catch (Exception ignored) {
                return null;
            }
        }
        for (DateTimeFormatter f :
                List.of(DateTimeFormatter.ISO_LOCAL_DATE, DateTimeFormatter.ofPattern("yyyy-M-d"))) {
            try {
                return Date.valueOf(LocalDate.parse(s, f));
            } catch (DateTimeParseException ignored) {
                // next
            }
        }
        return null;
    }

    static CourtRegion parseCourtRegion(String court) {
        if (!StringUtils.hasText(court)) {
            return CourtRegion.EMPTY;
        }
        String c = court.trim();
        String level = null;
        if (c.contains("最高人民法院")) {
            level = "最高";
        } else if (c.contains("高级人民法院")) {
            level = "高院";
        } else if (c.contains("中级人民法院")) {
            level = "中院";
        } else if (c.contains("专门") || c.contains("知识产权") || c.contains("海事")) {
            level = "专门";
        } else if (c.contains("人民法院")) {
            level = "基层";
        }
        String province = null;
        String city = null;
        String district = null;
        if (c.startsWith("北京") || c.contains("北京市")) {
            province = "北京市";
        } else if (c.startsWith("上海") || c.contains("上海市")) {
            province = "上海市";
        } else if (c.startsWith("天津") || c.contains("天津市")) {
            province = "天津市";
        } else if (c.startsWith("重庆") || c.contains("重庆市")) {
            province = "重庆市";
        } else {
            Matcher pm = Pattern.compile("^(.+?(?:省|自治区|维吾尔自治区|壮族自治区|回族自治区))").matcher(c);
            if (pm.find()) {
                province = pm.group(1);
            }
        }
        Matcher cm = Pattern.compile("([^省区]+?市)").matcher(c);
        if (cm.find()) {
            city = cm.group(1);
        }
        Matcher dm = Pattern.compile("([^市州盟]+?(?:区|县|旗))人民法院").matcher(c);
        if (dm.find()) {
            district = dm.group(1);
        }
        return new CourtRegion(level, province, city, district);
    }

    private static String truncate(String s, int max) {
        if (!StringUtils.hasText(s)) {
            return s;
        }
        String t = s.trim();
        return t.length() <= max ? t : t.substring(0, max);
    }

    record CourtRegion(String courtLevel, String province, String city, String district) {
        static final CourtRegion EMPTY = new CourtRegion(null, null, null, null);
    }
}
