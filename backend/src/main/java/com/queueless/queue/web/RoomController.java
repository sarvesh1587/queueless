package com.queueless.queue.web;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.queueless.queue.application.DisplayService;
import com.queueless.queue.application.RoomService;
import com.queueless.queue.domain.ServiceCounter;
import com.queueless.shared.security.CurrentUser;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
class RoomController {

    private final RoomService rooms;
    private final DisplayService displays;

    RoomController(RoomService rooms, DisplayService displays) {
        this.rooms = rooms;
        this.displays = displays;
    }

    @Schema(requiredProperties = {"id", "branchId", "name", "active", "version"})
    record RoomResponse(UUID id, UUID branchId, String name, UUID currentDoctorId, boolean active, int version) {
        static RoomResponse of(ServiceCounter c) {
            return new RoomResponse(c.getId(), c.getBranchId(), c.getName(), c.getCurrentDoctorId(), c.isActive(),
                    c.getVersion());
        }
    }

    record AddRoomRequest(@NotNull UUID branchId, @NotBlank @Size(max = 60) String name, UUID currentDoctorId) {
    }

    record UpdateRoomRequest(@NotBlank @Size(max = 60) String name, UUID currentDoctorId, @NotNull Boolean active,
                             @NotNull Integer version) {
    }

    @Schema(requiredProperties = {"id", "message", "endsAt"})
    record AnnouncementResponse(UUID id, String message, Instant endsAt) {
    }

    record AnnouncementRequest(@NotNull UUID branchId, @NotBlank @Size(min = 2, max = 280) String message,
                               @NotNull @Min(5) @Max(1440) Integer minutes) {
    }

    record AddDisplayRequest(@NotNull UUID branchId, @NotBlank @Size(min = 2, max = 60) String name,
                             @NotNull @Size(max = 50) @Schema(description = "Empty for every queue of the branch")
                             List<@NotNull UUID> queueIds) {
    }

    @Schema(requiredProperties = {"key"})
    record DisplayKeyResponse(@Schema(description = "Shown only once") String key) {
    }

    @GetMapping("/counters")
    List<RoomResponse> list(@AuthenticationPrincipal CurrentUser user) {
        return rooms.list(user).stream().map(RoomResponse::of).toList();
    }

    @PostMapping("/counters")
    @ResponseStatus(HttpStatus.CREATED)
    RoomResponse add(@AuthenticationPrincipal CurrentUser user, @Valid @RequestBody AddRoomRequest b) {
        return RoomResponse.of(rooms.add(user, b.branchId(), b.name(), b.currentDoctorId()));
    }

    @PatchMapping("/counters/{id}")
    RoomResponse update(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID id,
                        @Valid @RequestBody UpdateRoomRequest b) {
        return RoomResponse.of(rooms.update(user, id, b.name(), b.currentDoctorId(), b.active(), b.version()));
    }

    @PostMapping("/counters/{id}/take")
    RoomResponse take(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID id) {
        return RoomResponse.of(rooms.take(user, id));
    }

    @GetMapping("/announcements")
    List<AnnouncementResponse> announcements(@AuthenticationPrincipal CurrentUser user, @RequestParam UUID branchId) {
        return rooms.announcements(user, branchId).stream()
                .map(a -> new AnnouncementResponse(a.id(), a.message(), a.endsAt())).toList();
    }

    @PostMapping("/announcements")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void announce(@AuthenticationPrincipal CurrentUser user, @Valid @RequestBody AnnouncementRequest b) {
        rooms.announce(user, b.branchId(), b.message(), b.minutes());
    }

    @DeleteMapping("/announcements/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void removeAnnouncement(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID id) {
        rooms.removeAnnouncement(user, id);
    }

    @GetMapping("/displays")
    List<DisplayService.Screen> displays(@AuthenticationPrincipal CurrentUser user) {
        return displays.list(user);
    }

    @PostMapping("/displays")
    @ResponseStatus(HttpStatus.CREATED)
    DisplayKeyResponse addDisplay(@AuthenticationPrincipal CurrentUser user, @Valid @RequestBody AddDisplayRequest b) {
        return new DisplayKeyResponse(displays.add(user, b.branchId(), b.name(), b.queueIds()));
    }

    @DeleteMapping("/displays/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void switchOffDisplay(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID id) {
        displays.switchOff(user, id);
    }

    @GetMapping("/public/displays/{key}")
    ResponseEntity<DisplayService.Board> show(@PathVariable String key) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(displays.show(key));
    }
}
