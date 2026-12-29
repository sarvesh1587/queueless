package com.queueless.branch.application;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import com.queueless.branch.api.BranchDirectory;
import com.queueless.branch.domain.Branch;
import com.queueless.branch.persistence.BranchRepository;
import com.queueless.shared.error.BusinessException;
import com.queueless.shared.error.ErrorCode;
import com.queueless.shared.security.CurrentUser;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class BranchService implements BranchDirectory {

    private final BranchRepository branches;

    BranchService(BranchRepository branches) {
        this.branches = branches;
    }

    @PreAuthorize("hasAuthority('BRANCH_VIEW')")
    public List<Branch> list(CurrentUser user) {
        return branches.findAllByOrderByName().stream().filter(branch -> mayView(user, branch)).toList();
    }

    @PreAuthorize("hasAuthority('BRANCH_VIEW')")
    public Branch get(CurrentUser user, UUID id) {
        // Another hospital's branch, a branch outside one's own and a made-up ID all look the same.
        return branches.findInTenant(id)
                .filter(branch -> mayView(user, branch))
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    }

    @Override
    public Map<UUID, String> names() {
        return branches.findAll().stream().collect(Collectors.toMap(Branch::getId, Branch::getName));
    }

    private static boolean mayView(CurrentUser user, Branch branch) {
        return user.branchId() == null || user.branchId().equals(branch.getId());
    }
}
