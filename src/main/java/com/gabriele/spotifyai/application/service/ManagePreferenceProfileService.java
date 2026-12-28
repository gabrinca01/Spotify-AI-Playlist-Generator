package com.gabriele.spotifyai.application.service;

import com.gabriele.spotifyai.application.dto.command.SavePreferenceProfileCommand;
import com.gabriele.spotifyai.application.dto.result.UserPreferencesResult;
import com.gabriele.spotifyai.application.port.in.ManagePreferencesUseCase;
import com.gabriele.spotifyai.application.port.out.CurrentUserPort;
import com.gabriele.spotifyai.application.port.out.PreferenceMemoryRepositoryPort;
import com.gabriele.spotifyai.application.port.out.UserPreferenceProfileRepositoryPort;
import com.gabriele.spotifyai.domain.preference.ConfirmationStatus;
import com.gabriele.spotifyai.domain.preference.PreferenceMemory;
import com.gabriele.spotifyai.domain.preference.StructuredPreferences;
import com.gabriele.spotifyai.domain.preference.UserPreferenceProfile;
import com.gabriele.spotifyai.domain.user.UserId;
import com.gabriele.spotifyai.shared.exception.ValidationException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Application service for structured preferences and canonical free-text memories.
 *
 * <p>The owner is always resolved through {@link CurrentUserPort}. Logs contain user IDs
 * and counts only, never preference text.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ManagePreferenceProfileService implements ManagePreferencesUseCase {

    /**
     * Shared by onboarding and by confirming a suggestion. Pending suggestions do not
     * count toward it.
     */
    public static final int MAX_CONFIRMED_MEMORIES = 50;

    private final CurrentUserPort currentUserPort;
    private final UserPreferenceProfileRepositoryPort profileRepositoryPort;
    private final PreferenceMemoryRepositoryPort memoryRepositoryPort;
    private ManagePreferenceProfileService self;

    @Autowired(required = false)
    void setSelf(@Lazy ManagePreferenceProfileService self) {
        this.self = self;
    }

    @Override
    public UserPreferencesResult getPreferences() {
        return loadPreferences(currentUserPort.getCurrentUserId());
    }

    @Override
    public UserPreferencesResult saveProfile(SavePreferenceProfileCommand command) {
        try {
            return inTransaction().saveProfileInTransaction(command);
        } catch (DataIntegrityViolationException ex) {
            log.info("Retrying preference save after a concurrent duplicate");
            return inTransaction().saveProfileInTransaction(command);
        }
    }

    @Transactional
    public UserPreferencesResult saveProfileInTransaction(SavePreferenceProfileCommand command) {
        UserId userId = currentUserPort.getCurrentUserId();
        StructuredPreferences preferences = toStructuredPreferences(command);

        List<PreferenceMemory> existing =
                memoryRepositoryPort.findByUserIdAndStatus(userId, ConfirmationStatus.CONFIRMED);
        List<PreferenceMemory> newMemories = newOnboardingMemories(userId, command.freeTextPreferences(), existing);
        if (existing.size() + newMemories.size() > MAX_CONFIRMED_MEMORIES) {
            throw new ValidationException("freeTextPreferences",
                    "at most " + MAX_CONFIRMED_MEMORIES + " saved preferences are allowed");
        }

        profileRepositoryPort.upsert(UserPreferenceProfile.of(userId, preferences));
        if (!newMemories.isEmpty()) {
            memoryRepositoryPort.insertAll(newMemories);
        }
        log.info("Preferences saved: userId={} newMemories={}", userId.value(), newMemories.size());
        return loadPreferences(userId);
    }

    @Override
    @Transactional
    public void deleteAllPreferences() {
        UserId userId = currentUserPort.getCurrentUserId();
        int deletedMemories = memoryRepositoryPort.deleteAllByUserId(userId);
        profileRepositoryPort.deleteByUserId(userId);
        log.info("Preferences deleted: userId={} memories={}", userId.value(), deletedMemories);
    }

    private UserPreferencesResult loadPreferences(UserId userId) {
        return new UserPreferencesResult(
                profileRepositoryPort.findByUserId(userId),
                memoryRepositoryPort.findByUserIdAndStatus(userId, ConfirmationStatus.CONFIRMED),
                memoryRepositoryPort.countByUserIdAndStatus(userId, ConfirmationStatus.PENDING));
    }

    private static StructuredPreferences toStructuredPreferences(SavePreferenceProfileCommand command) {
        try {
            return new StructuredPreferences(
                    command.preferredGenres(),
                    command.preferredDecades(),
                    command.preferredMoods(),
                    command.energy(),
                    command.instrumental(),
                    command.explicitContent());
        } catch (IllegalArgumentException ex) {
            throw new ValidationException(ex.getMessage());
        }
    }

    private ManagePreferenceProfileService inTransaction() {
        return self == null ? this : self;
    }

    private static List<PreferenceMemory> newOnboardingMemories(
            UserId userId, List<String> freeText, List<PreferenceMemory> existing) {
        if (freeText == null || freeText.isEmpty()) {
            return List.of();
        }
        Set<String> seen = new HashSet<>();
        existing.forEach(memory -> seen.add(memory.comparisonKey()));
        List<PreferenceMemory> created = new ArrayList<>();
        for (String text : freeText) {
            PreferenceMemory memory;
            try {
                memory = PreferenceMemory.confirmedFromOnboarding(userId, text);
            } catch (IllegalArgumentException ex) {
                throw new ValidationException("freeTextPreferences", ex.getMessage());
            }
            if (seen.add(memory.comparisonKey())) {
                created.add(memory);
            }
        }
        return created;
    }
}
