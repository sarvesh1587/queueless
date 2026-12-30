package com.queueless.shared.security;

import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.UUID;

import com.queueless.support.Browser;
import com.queueless.support.Hospital;
import com.queueless.support.IntegrationTest;
import com.queueless.support.Json;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Who may call what, for every endpoint. Each call names records of another hospital, so an allowed role must get
 * 404 and every other role 403. A new endpoint makes this test fail until it is listed here.
 *
 * <p>Letters: S super admin, A hospital admin, M branch manager, R receptionist, D doctor, P patient.
 */
class AccessMatrixIT extends IntegrationTest {

    private static final String MATRIX = """
            GET    /analytics/report?from=2026-01-01&to=2026-01-02&branchId={branch}      AM
            GET    /analytics/report.csv?from=2026-01-01&to=2026-01-02&branchId={branch}  AM
            GET    /simulations                             AM
            POST   /simulations                             AM     {"queueId":"{queue}","date":"2026-01-01","doctors":1,"visitChangePercent":0,"arrivalChangePercent":0,"openingChangeMinutes":0}
            GET    /slots?doctorId={doctor}&consultationTypeId={visitType}&date=2027-01-01  MRP
            POST   /appointments                            MRP    {"patientId":"{patient}","doctorId":"{doctor}","consultationTypeId":"{visitType}","startsAt":"2027-01-01T05:00:00Z"}
            GET    /appointments?branchId={branch}&date=2027-01-01  MRD
            GET    /appointments/{appointment}              MRDP
            GET    /patients/{patient}/appointments         MR
            POST   /appointments/{appointment}/confirm      MRP
            POST   /appointments/{appointment}/cancel       MRP    {}
            POST   /appointments/{appointment}/reschedule   MRP    {"startsAt":"2027-01-01T05:00:00Z"}
            POST   /appointments/{appointment}/check-in     MR
            POST   /appointments/{appointment}/accept-offer   P
            POST   /appointments/{appointment}/decline-offer  P
            GET    /waitlist?branchId={branch}              MR
            POST   /waitlist                                MRP    {"patientId":"{patient}","consultationTypeId":"{visitType}","dateFrom":"2027-01-01","dateTo":"2027-01-01"}
            DELETE /waitlist/{waitlist}                     MRP
            GET    /audit-logs                              A
            GET    /staff                                   AM
            POST   /staff                                   AM     {"email":"new@example.com","fullName":"New Person","role":"RECEPTIONIST","branchId":"{branch}","canSetUrgency":false}
            PATCH  /staff/{assignment}                      AM     {"canSetUrgency":true}
            DELETE /staff/{assignment}                      AM
            POST   /staff/{assignment}/invite               AM
            GET    /branches                                AMRD
            GET    /branches/{branch}                       AMRD
            POST   /branches                                A      {"name":"New Branch","code":"NEW","timezone":"Asia/Kolkata"}
            PATCH  /branches/{branch}                       A      {"name":"New name","timezone":"Asia/Kolkata","active":true,"version":0}
            GET    /branches/{branch}/hours                 AMRD
            PUT    /branches/{branch}/hours                 A      {"days":[]}
            GET    /branches/{branch}/holidays              AMRD
            POST   /branches/{branch}/holidays              A      {"date":"2027-01-01","name":"New Year"}
            DELETE /branches/{branch}/holidays/{holiday}    A
            GET    /departments                             AMRD
            POST   /departments                             A      {"branchId":"{branch}","name":"New","code":"NEW","noShowAfterMinutes":30}
            PATCH  /departments/{department}                A      {"name":"New","noShowAfterMinutes":30,"active":true,"version":0}
            GET    /consultation-types                      AMRD
            POST   /consultation-types                      A      {"departmentId":"{department}","name":"New","durationMinutes":15}
            PATCH  /consultation-types/{visitType}          A      {"name":"New","durationMinutes":15,"active":true,"version":0}
            GET    /doctors                                 AMRD
            GET    /doctors/today                           AMRD
            POST   /doctors                                 A      {"email":"doc@example.com","fullName":"New Doctor","departmentId":"{department}","displayName":"Dr New"}
            PATCH  /doctors/{doctor}                        A      {"departmentId":"{department}","displayName":"Dr New","active":true,"version":0}
            GET    /doctors/{doctor}/schedule               AMRD
            PUT    /doctors/{doctor}/schedule               A      {"shifts":[]}
            GET    /doctors/{doctor}/time-off               AMRD
            POST   /doctors/{doctor}/time-off               AMD    {"startsAt":"2027-01-01T05:00:00Z","endsAt":"2027-01-02T05:00:00Z"}
            DELETE /doctors/{doctor}/time-off/{timeOff}     AMD
            GET    /doctors/me/summary                      D
            GET    /patients?query=ab                       MR
            POST   /patients                                R      {"fullName":"New Patient"}
            GET    /patients/{patient}                      MR
            PATCH  /patients/{patient}                      R      {"fullName":"New Patient","version":0}
            POST   /patients/{patient}/link-code            R
            GET    /queues                                  AMRD
            POST   /queues                                  A      {"departmentId":"{department}","name":"New","code":"N","allowsRemoteJoin":false}
            PATCH  /queues/{queue}                          A      {"name":"New","allowsRemoteJoin":false,"active":true,"version":0}
            GET    /queues/{queue}/policy                   AMRD
            PUT    /queues/{queue}/policy                   A      {"appointmentBonus":0,"priorityBonus":0,"urgentBonus":0,"returningBonus":0,"maxBonus":0,"agingAfterMinutes":0,"agingFactor":1,"streakLimit":1,"streakWaitMinutes":0,"graceMinutes":0,"urgentAlertMinutes":1,"version":0}
            GET    /queues/live?branchId={branch}           AMRD
            GET    /queues/{queue}/live                     AMRD
            POST   /queues/{queue}/pause                    AMD    {}
            POST   /queues/{queue}/resume                   AMD
            POST   /queues/{queue}/close                    AM
            POST   /queues/{queue}/tokens                   MR     {"patientId":"{patient}"}
            POST   /queues/{queue}/call-next                MRD    {}
            GET    /tokens/{token}/history                  AMRD
            POST   /tokens/{token}/call                     MRD    {}
            POST   /tokens/{token}/recall                   MRD
            POST   /tokens/{token}/skip                     MRD
            POST   /tokens/{token}/hold                     MRD    {}
            POST   /tokens/{token}/release                  MRD
            POST   /tokens/{token}/cancel                   MRD    {}
            POST   /tokens/{token}/no-show                  MRD
            POST   /tokens/{token}/start                    D
            POST   /tokens/{token}/complete                 D
            POST   /tokens/{token}/urgency                  D      {"urgency":"URGENT"}
            POST   /tokens/{token}/reassign                 MR     {"queueId":"{queue}"}
            GET    /counters                                AMRD
            POST   /counters                                AM     {"branchId":"{branch}","name":"Room"}
            PATCH  /counters/{room}                         AM     {"name":"Room","active":true,"version":0}
            POST   /counters/{room}/take                    D
            GET    /announcements?branchId={branch}         AMRD
            POST   /announcements                           AM     {"branchId":"{branch}","message":"Hello","minutes":5}
            DELETE /announcements/{announcement}            AM
            GET    /displays                                AM
            POST   /displays                                AM     {"branchId":"{branch}","name":"Lobby","queueIds":[]}
            DELETE /displays/{display}                      AM
            GET    /me/appointments                         P
            GET    /me/waitlist                             P
            GET    /me/tokens                               P
            GET    /me/queues                               P
            GET    /me/visits                               P
            POST   /me/tokens                               P      {"queueId":"{queue}"}
            POST   /me/tokens/{token}/leave                 P
            POST   /me/tokens/{token}/feedback              P      {"rating":5}
            GET    /platform/usage                          S
            GET    /platform/users?email=ab                 S
            PATCH  /platform/users/{nobody}/status          S      {"status":"ACTIVE"}
            DELETE /platform/users/{nobody}/two-factor      S
            GET    /platform/organizations                  S
            PATCH  /platform/organizations/{nobody}/status  S      {"status":"ACTIVE","version":0}
            GET    /platform/settings                       S
            PUT    /platform/settings                       S      {"applicationsOpen":true,"bookingHorizonDays":60,"reminderLeadHours":24,"offerMinutes":30,"version":-1}
            GET    /platform/messaging                      S
            POST   /platform/messaging/nobody/replay        S
            """;

    /** Open to everyone, or to everyone who is signed in, and tested in their own classes. */
    private static final List<String> ELSEWHERE = List.of("/auth/", "/directory/", "/public/",
            "/organizations/applications", "/me ", "/me/context", "/me/hospitals", "/me/patient-links",
            "/me/notifications", "/me/two-factor", "/me/email-confirmation");

    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    private RequestMappingHandlerMapping mappings;

    private record Rule(String method, String path, String roles, String body) {
        static Rule parse(String line) {
            String[] parts = line.strip().split("\\s+", 4);
            String rest = parts.length > 3 ? parts[3].strip() : "";
            return new Rule(parts[0], parts[1], parts[2], rest.startsWith("{") ? rest : null);
        }
    }

    private static List<Rule> rules() {
        return MATRIX.lines().map(Rule::parse).toList();
    }

    @Test
    void everyEndpointIsListed() {
        TreeSet<String> missing = new TreeSet<>();
        mappings.getHandlerMethods().keySet().forEach(info -> info.getPatternValues().stream()
                .filter(path -> path.startsWith("/api/v1/")).forEach(path -> info.getMethodsCondition().getMethods()
                        .forEach(method -> missing.add(method + " " + path.substring("/api/v1".length())))));
        missing.removeIf(endpoint -> ELSEWHERE.stream().anyMatch(known -> (endpoint + " ").contains(known)));
        List<String> listed = rules().stream()
                .map(rule -> rule.method() + " " + rule.path().replaceAll("\\?.*", "").replace("/nobody/", "/{x}/")
                        .replaceAll("\\{[^}]*}", "{x}")).toList();
        missing.removeIf(endpoint -> listed.contains(endpoint.replaceAll("\\{[^}]*}", "{x}")));
        assertThat(missing).isEmpty();
    }

    @Test
    void rolesReachOnlyWhatTheyMayAndNeverAnotherHospital() throws Exception {
        clock.moveToNext(LocalTime.of(10, 0));
        Map<String, UUID> foreign = foreignRecords();
        Hospital own = hospital("Own Hospital");
        String superEmail = uniqueEmail();
        assignRole(createUser(superEmail), "SUPER_ADMIN", null, null);
        Map<Character, Browser> roles = Map.of('S', signedInAs(superEmail), 'A', own.as("HOSPITAL_ADMIN"),
                'M', own.as("BRANCH_MANAGER"), 'R', own.as("RECEPTIONIST"), 'D', own.asDoctor(), 'P', own.asNewPatient());
        List<String> wrong = new ArrayList<>();
        for (Rule rule : rules()) {
            String path = "/api/v1" + fill(rule.path(), foreign);
            boolean namesRecord = rule.path().contains("{") || (rule.body() != null && rule.body().contains("\"{"))
                    || rule.path().contains("nobody");
            int signedOut = call(newBrowser(), rule, path, foreign);
            if (signedOut != 401) {
                wrong.add("signed out %s %s: %d".formatted(rule.method(), rule.path(), signedOut));
            }
            for (var role : roles.entrySet()) {
                int status = call(role.getValue(), rule, path, foreign);
                boolean allowed = rule.roles().indexOf(role.getKey()) >= 0;
                boolean right = !allowed ? status == 403
                        : namesRecord ? status == 404 || showsNothing(rule, status, role.getKey())
                        : status < 400 || status == 409 || status == 422;
                if (!right) {
                    wrong.add("%s %s %s: %d".formatted(role.getKey(), rule.method(), rule.path(), status));
                }
            }
        }
        assertThat(wrong).isEmpty();
    }

    /**
     * The branch in a new staff member is a choice in the form, so naming a foreign one is a form error. An
     * administrator covers all branches, so for a foreign branch these lists are simply empty.
     */
    private static boolean showsNothing(Rule rule, int status, char role) {
        if (rule.method().equals("POST") && rule.path().equals("/staff")) {
            return status == 422 || status == 403;
        }
        return role == 'A' && status == 200 && rule.method().equals("GET")
                && (rule.path().startsWith("/queues/live") || rule.path().startsWith("/analytics"));
    }

    private static int call(Browser who, Rule rule, String path, Map<String, UUID> ids) throws Exception {
        String body = rule.body() == null ? null : fill(rule.body(), ids);
        return (switch (rule.method()) {
            case "GET" -> who.get(path);
            case "PUT" -> who.put(path, body);
            case "PATCH" -> who.patch(path, body);
            case "DELETE" -> who.delete(path);
            default -> who.command(path, body);
        }).response().getStatus();
    }

    private static String fill(String text, Map<String, UUID> ids) {
        String result = text;
        for (var id : ids.entrySet()) {
            result = result.replace("{" + id.getKey() + "}", id.getValue().toString());
        }
        return result;
    }

    /** One real record of each kind, in a hospital none of the callers belongs to. */
    private Map<String, UUID> foreignRecords() throws Exception {
        Hospital other = hospital("Other Hospital");
        Map<String, UUID> ids = new HashMap<>(Map.of("branch", other.branch, "department", other.department,
                "visitType", other.visitType, "doctor", other.doctor, "nobody", UUID.randomUUID()));
        ids.put("queue", other.addQueue(other.doctor, "X"));
        ids.put("patient", other.addPatient("Someone"));
        ids.put("assignment", ownerDb.sql("SELECT id FROM role_assignment WHERE user_id = ?").param(other.doctorUser)
                .query(UUID.class).single());
        Browser desk = other.as("RECEPTIONIST");
        Browser manager = other.as("BRANCH_MANAGER");
        ids.put("appointment", UUID.fromString(desk.command("/api/v1/appointments", Json.of("patientId",
                ids.get("patient"), "doctorId", other.doctor, "consultationTypeId", other.visitType, "startsAt",
                clock.todayAt(15, 0).toString())).expectStatus(201).json("$.id")));
        ids.put("token", UUID.fromString(desk.command("/api/v1/queues/" + ids.get("queue") + "/tokens",
                Json.of("patientId", ids.get("patient"))).expectStatus(201).json("$.id")));
        desk.post("/api/v1/waitlist", Json.of("patientId", ids.get("patient"), "consultationTypeId", other.visitType,
                "dateFrom", clock.today(), "dateTo", clock.today())).expectStatus(204);
        manager.post("/api/v1/counters", Json.of("branchId", other.branch, "name", "Room")).expectStatus(201);
        manager.post("/api/v1/announcements", Json.of("branchId", other.branch, "message", "Hello", "minutes", 60))
                .expectStatus(204);
        manager.post("/api/v1/displays", Json.of("branchId", other.branch, "name", "Lobby", "queueIds", List.of()))
                .expectStatus(201);
        for (var table : Map.of("waitlist", "waitlist_entry", "room", "service_counter", "announcement", "announcement",
                "display", "display_screen").entrySet()) {
            ids.put(table.getKey(), ownerDb.sql("SELECT id FROM " + table.getValue() + " WHERE organization_id = ?")
                    .param(other.id).query(UUID.class).single());
        }
        ids.put("holiday", UUID.randomUUID());
        ids.put("timeOff", UUID.randomUUID());
        return ids;
    }
}
