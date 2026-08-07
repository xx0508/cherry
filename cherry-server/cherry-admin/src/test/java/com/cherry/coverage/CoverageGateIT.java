package com.cherry.coverage;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * §11/§12.1 覆盖率门槛（P4 起生效）：解析 jacoco:report-aggregate 产出的 jacoco.csv，
 * 校验整体 LINE 回归基线 + 关键模块（数据范围/缓存/审计 §11「关键模块要求更高」）更高下限。
 *
 * <p>由 maven-failsafe-plugin 在 integration-test 阶段运行（默认 {@code **&#47;*IT.java}）；
 * jacoco:report-aggregate 同阶段先产出 CSV（pom 声明顺序：jacoco 在 failsafe 之前）。
 *
 * <p>背景：jacoco:check 无法跨模块聚合——centralized tests 下仅见本模块 outputDirectory
 * （即 cherry-admin 壳类），恒通过；故以本 IT 解析聚合 CSV 实现真实跨模块门槛。
 * 纯 Java，无 groovy/JSR-223 引擎依赖（JDK25 原生）。
 *
 * <p>仅在真实 MySQL/Redis 全链路（{@code cherry.test.realmysql=true}）下运行：覆盖率数据
 * 由各 flow 测试（session/security/openapi/datascope/monitor/dict-config/tenant-onboarding）建立，
 * CI（GHA）无内部 infra 192.168.100.109，flow 测试跳过 -> 聚合覆盖残缺，门禁无意义故同条件跳过。
 * CI 仍经 jacoco:report-aggregate 产出报告供查看，只是不在 CI 相位 gate。
 *
 * <p>CSV 列：GROUP,PACKAGE,CLASS,INSTRUCTION_MISSED,INSTRUCTION_COVERED,
 * BRANCH_MISSED,BRANCH_COVERED,LINE_MISSED,LINE_COVERED,COMPLEXITY_*,METHOD_*
 * （f[7]=LINE_MISSED, f[8]=LINE_COVERED）。
 */
@EnabledIfSystemProperty(named = "cherry.test.realmysql", matches = "true")
class CoverageGateIT {

    /** §11 整体回归基线（当前 ~59.5%，留 4.5pp 回归余量）。 */
    private static final double OVERALL_LINE_MIN = 0.55;
    /** §11 关键模块（鉴权/数据范围/缓存/审计）更高下限。 */
    private static final double CRITICAL_LINE_MIN = 0.85;
    private static final Map<String, Double> CRITICAL = new LinkedHashMap<>();

    static {
        CRITICAL.put("com.cherry.framework.datascope", CRITICAL_LINE_MIN);
        CRITICAL.put("com.cherry.framework.cache", CRITICAL_LINE_MIN);
        CRITICAL.put("com.cherry.framework.core.audit", CRITICAL_LINE_MIN);
    }

    @Test
    void enforceCoverageThresholds() throws Exception {
        Path csv = Path.of("target", "site", "jacoco-aggregate", "jacoco.csv");
        assertTrue(Files.exists(csv),
                "聚合 CSV 不存在: " + csv.toAbsolutePath() + "（需 jacoco:report-aggregate 先于本 IT 运行）");

        Map<String, long[]> pkg = new LinkedHashMap<>(); // pkg -> [lineMissed, lineCovered]
        long totMissed = 0;
        long totCovered = 0;
        for (String line : Files.readAllLines(csv)) {
            if (line.startsWith("GROUP,")) {
                continue; // header
            }
            String[] f = line.split(",");
            if (f.length < 9) {
                continue;
            }
            long lm = Long.parseLong(f[7]);
            long lc = Long.parseLong(f[8]);
            pkg.computeIfAbsent(f[1], k -> new long[2]);
            pkg.get(f[1])[0] += lm;
            pkg.get(f[1])[1] += lc;
            totMissed += lm;
            totCovered += lc;
        }

        StringBuilder report = new StringBuilder();
        double overall = ratio(totMissed, totCovered);
        report.append(String.format("JaCoCo gate: 整体 LINE = %.1f%% (%d/%d)%n",
                overall * 100, totCovered, totMissed + totCovered));

        List<String> failures = new ArrayList<>();
        if (overall < OVERALL_LINE_MIN) {
            failures.add(String.format("整体 LINE %.1f%% < %.0f%%", overall * 100, OVERALL_LINE_MIN * 100));
        }
        for (Map.Entry<String, Double> e : CRITICAL.entrySet()) {
            long[] s = pkg.get(e.getKey());
            if (s == null || s[0] + s[1] == 0) {
                report.append(String.format("JaCoCo gate: 关键模块 %s 不在报告（跳过）%n", e.getKey()));
                continue;
            }
            double r = ratio(s[0], s[1]);
            report.append(String.format("JaCoCo gate: %s LINE = %.1f%%%n", e.getKey(), r * 100));
            if (r < e.getValue()) {
                failures.add(String.format("%s LINE %.1f%% < %.0f%%", e.getKey(), r * 100, e.getValue() * 100));
            }
        }
        System.out.println(report);
        if (!failures.isEmpty()) {
            fail("JaCoCo gate 失败（覆盖率低于下限）:\n  - " + String.join("\n  - ", failures));
        }
        System.out.println("JaCoCo gate: 通过（整体 + 关键模块均达下限）");
    }

    private static double ratio(long missed, long covered) {
        return (missed + covered) == 0 ? 1.0 : (double) covered / (missed + covered);
    }
}
