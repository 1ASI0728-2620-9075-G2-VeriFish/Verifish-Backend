package io.github.rafaviv.yakubackend.shared.security;

/**
 * Outbound port to check that a user is an operator of a farm without coupling
 * the Equipment bounded context to IAM.
 */
public interface OperatorMembershipResolver {

    boolean isOperatorOfFarm(Long userId, Long farmId);
}
