package com.queueless.branch.web;

import java.util.List;
import java.util.UUID;

import com.queueless.branch.application.BranchService;
import com.queueless.branch.domain.Branch;
import com.queueless.shared.security.CurrentUser;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/branches")
class BranchController {

    private final BranchService branches;

    BranchController(BranchService branches) {
        this.branches = branches;
    }

    record BranchResponse(UUID id, String name, String code, String timezone, String address, boolean active,
                          int version) {
        static BranchResponse of(Branch branch) {
            return new BranchResponse(branch.getId(), branch.getName(), branch.getCode(), branch.getTimezone(),
                    branch.getAddress(), branch.isActive(), branch.getVersion());
        }
    }

    @GetMapping
    List<BranchResponse> list(@AuthenticationPrincipal CurrentUser user) {
        return branches.list(user).stream().map(BranchResponse::of).toList();
    }

    @GetMapping("/{id}")
    BranchResponse get(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID id) {
        return BranchResponse.of(branches.get(user, id));
    }
}
