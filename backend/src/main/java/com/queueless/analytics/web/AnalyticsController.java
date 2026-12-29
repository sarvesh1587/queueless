package com.queueless.analytics.web;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import com.queueless.analytics.application.CsvWriter;
import com.queueless.analytics.application.PlatformOverview;
import com.queueless.analytics.application.ReportService;
import com.queueless.analytics.application.ReportService.Report;
import com.queueless.analytics.application.SimulationService;
import com.queueless.shared.security.CurrentUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
class AnalyticsController {

    private final ReportService reports;
    private final SimulationService simulations;
    private final PlatformOverview platform;

    AnalyticsController(ReportService reports, SimulationService simulations, PlatformOverview platform) {
        this.reports = reports;
        this.simulations = simulations;
        this.platform = platform;
    }

    record SimulationRequest(@NotNull UUID queueId, @NotNull LocalDate date, @NotNull @Min(1) @Max(20) Integer doctors,
                             @NotNull @Min(-80) @Max(200) Integer visitChangePercent,
                             @NotNull @Min(-90) @Max(200) Integer arrivalChangePercent,
                             @NotNull @Min(-180) @Max(180) Integer openingChangeMinutes) {
    }

    @GetMapping("/analytics/report")
    Report report(@AuthenticationPrincipal CurrentUser user, @RequestParam(required = false) UUID branchId,
                  @RequestParam(required = false) UUID departmentId, @RequestParam(required = false) UUID doctorId,
                  @RequestParam LocalDate from, @RequestParam LocalDate to) {
        return reports.report(user, new ReportService.Filter(branchId, departmentId, doctorId, from, to));
    }

    /** The same numbers as on screen, one block under the other. */
    @GetMapping(value = "/analytics/report.csv", produces = "text/csv")
    ResponseEntity<byte[]> export(@AuthenticationPrincipal CurrentUser user, @RequestParam(required = false) UUID branchId,
                                  @RequestParam(required = false) UUID departmentId,
                                  @RequestParam(required = false) UUID doctorId, @RequestParam LocalDate from, @RequestParam LocalDate to) {
        Report report = reports.report(user, new ReportService.Filter(branchId, departmentId, doctorId, from, to));
        List<List<?>> rows = new ArrayList<>();
        rows.add(List.of("Date", "Tokens", "Served", "Missed", "Average wait (min)"));
        report.days().forEach(d -> rows.add(Arrays.asList(d.date(), d.issued(), d.served(), d.missed(), d.averageWait())));
        addGroups(rows, "Department", report.departments());
        addGroups(rows, "Doctor", report.doctors());
        return ResponseEntity.ok().contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"queueless-%s-to-%s.csv\"".formatted(from, to))
                .body(CsvWriter.write(rows).getBytes(StandardCharsets.UTF_8));
    }

    private static void addGroups(List<List<?>> rows, String title, List<ReportService.Group> groups) {
        rows.add(List.of());
        rows.add(List.of(title, "Served", "Missed", "Average wait (min)", "Average visit (min)", "Rating", "Busy (%)"));
        groups.forEach(g -> rows.add(Arrays.asList(g.name(), g.served(), g.missed(), g.averageWait(),
                g.averageVisit(), g.rating(), g.busyPercent())));
    }

    @GetMapping("/simulations")
    List<SimulationService.Result> recent(@AuthenticationPrincipal CurrentUser user) {
        return simulations.recent(user);
    }

    @PostMapping("/simulations")
    SimulationService.Result simulate(@AuthenticationPrincipal CurrentUser user,
                                      @Valid @RequestBody SimulationRequest b) {
        return simulations.run(user, new SimulationService.Scenario(b.queueId(), b.date(), b.doctors(),
                b.visitChangePercent(), b.arrivalChangePercent(), b.openingChangeMinutes()));
    }

    @GetMapping("/platform/usage")
    List<PlatformOverview.Usage> usage() {
        return platform.usage();
    }
}
