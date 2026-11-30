package io.github.rafaviv.yakubackend.iam.interfaces.acl;

import io.github.rafaviv.yakubackend.iam.domain.model.valueobjects.Roles;
import io.github.rafaviv.yakubackend.iam.infrastructure.persistence.jpa.repositories.UserRepository;
import io.github.rafaviv.yakubackend.shared.security.OperatorMembershipResolver;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OperatorMembershipResolverImpl implements OperatorMembershipResolver {

    private final UserRepository userRepository;

    public OperatorMembershipResolverImpl(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isOperatorOfFarm(Long userId, Long farmId) {
        return userRepository.findById(userId)
                .filter(user -> farmId != null && farmId.equals(user.getFarmId()))
                .map(user -> user.getRoles().stream().anyMatch(role -> role.getName() == Roles.OPERATOR))
                .orElse(false);
    }
}
