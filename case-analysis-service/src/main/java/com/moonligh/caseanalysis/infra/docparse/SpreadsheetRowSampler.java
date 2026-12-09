package com.moonligh.caseanalysis.infra.docparse;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.PriorityQueue;
import org.springframework.util.StringUtils;

/**
 * Excel 行窗：首尾必留 + 中间按重要性保留 top-K，避免先装入全表再截断。
 */
final class SpreadsheetRowSampler {

    private final int headRows;
    private final int tailRows;
    private final int midKeep;
    private final int maxScanRows;
    private final int highMinChars;

    private final List<String> head = new ArrayList<>();
    private final List<String> tailRing = new ArrayList<>();
    /** 中间候选：小顶堆按 score 升序，容量 midKeep */
    private final PriorityQueue<ScoredLine> midHeap;
    private int scannedPhysical;
    private int totalPhysical;
    private boolean scanCapped;

    SpreadsheetRowSampler(int headRows, int tailRows, int midKeep, int maxScanRows, int highMinChars) {
        this.headRows = Math.max(1, headRows);
        this.tailRows = Math.max(0, tailRows);
        this.midKeep = Math.max(0, midKeep);
        this.maxScanRows = Math.max(this.headRows + this.tailRows + 1, maxScanRows);
        this.highMinChars = Math.max(20, highMinChars);
        this.midHeap = new PriorityQueue<>(Comparator.comparingInt(ScoredLine::score));
    }

    /**
     * @return false 表示已达扫行上限，调用方应停止读行（仍可 finish）
     */
    boolean offer(String line) {
        if (!StringUtils.hasText(line)) {
            return true;
        }
        totalPhysical++;
        if (scannedPhysical >= maxScanRows) {
            scanCapped = true;
            return false;
        }
        scannedPhysical++;
        if (head.size() < headRows) {
            head.add(line);
            return true;
        }
        // 进入中间/尾部环：先推进尾环，被挤出的进入 mid 候选
        tailRing.add(line);
        if (tailRing.size() > tailRows) {
            String evicted = tailRing.remove(0);
            maybeKeepMid(evicted);
        }
        return true;
    }

    private void maybeKeepMid(String line) {
        if (midKeep <= 0 || !StringUtils.hasText(line)) {
            return;
        }
        int score = PageImportanceScorer.scoreText(line, highMinChars);
        // 极低分行不占名额（纯空序号等）
        if (score < 8 && midHeap.size() >= midKeep) {
            return;
        }
        midHeap.offer(new ScoredLine(score, line));
        while (midHeap.size() > midKeep) {
            midHeap.poll();
        }
    }

    FinishResult finish() {
        List<ScoredLine> mid = new ArrayList<>(midHeap);
        mid.sort(Comparator.comparingInt(ScoredLine::score).reversed());
        List<String> midLines = new ArrayList<>();
        for (ScoredLine s : mid) {
            midLines.add(s.line());
        }
        return new FinishResult(
                List.copyOf(head),
                List.copyOf(midLines),
                List.copyOf(tailRing),
                totalPhysical,
                scannedPhysical,
                scanCapped);
    }

    record FinishResult(
            List<String> head,
            List<String> mid,
            List<String> tail,
            int totalPhysical,
            int scannedPhysical,
            boolean scanCapped) {

        String buildBody(int fullRowsThreshold) {
            if (totalPhysical <= fullRowsThreshold && mid.isEmpty() && !scanCapped) {
                // 小表：head+tail 即全部（tail 可能空，head 含全部）
                List<String> all = new ArrayList<>(head);
                all.addAll(tail);
                return String.join("\n", all).trim();
            }
            StringBuilder sb = new StringBuilder();
            for (String h : head) {
                sb.append(h).append('\n');
            }
            int omitted = Math.max(0, totalPhysical - head.size() - mid.size() - tail.size());
            if (!mid.isEmpty()) {
                sb.append("…（中间按重要性保留 ").append(mid.size()).append(" 行）…\n");
                for (String m : mid) {
                    sb.append(m).append('\n');
                }
            }
            if (omitted > 0 || scanCapped) {
                sb.append("…（另省略约 ").append(omitted);
                if (scanCapped) {
                    sb.append(" 行，已达扫行上限");
                }
                sb.append("）…\n");
            } else if (mid.isEmpty() && totalPhysical > head.size() + tail.size()) {
                sb.append("…（中间省略 ")
                        .append(totalPhysical - head.size() - tail.size())
                        .append(" 行）…\n");
            }
            for (String t : tail) {
                sb.append(t).append('\n');
            }
            return sb.toString().trim();
        }
    }

    private record ScoredLine(int score, String line) {}
}
