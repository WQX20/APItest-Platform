package com.apitest.platform.runner;

/** 控制台报告输出。 */
public final class ReportPrinter {

    private ReportPrinter() {
    }

    public static void print(RunReport report) {
        System.out.println("被测服务: " + report.baseUrl() + "  开始时间: " + report.startedAt());
        System.out.println("------------------------------------------------------------");
        for (CaseResult result : report.results()) {
            System.out.println(result.status() + " | " + result.name() + " | HTTP " + result.httpStatus()
                    + " | " + result.durationMs() + "ms | " + result.detail());
        }
        System.out.println("------------------------------------------------------------");
        System.out.println("total=" + report.results().size()
                + " pass=" + report.passed()
                + " fail=" + report.failed()
                + " skip=" + report.skipped());
    }
}
