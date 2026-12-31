package com.wild.corp.adhesion.services;

import com.wild.corp.adhesion.models.Activite;
import com.wild.corp.adhesion.models.Adhesion;
import com.wild.corp.adhesion.models.Paiement;
import com.wild.corp.adhesion.models.Section;
import com.wild.corp.adhesion.repository.AdhesionRepository;
import com.wild.corp.adhesion.repository.SectionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AdhesionManagementAccessTest {
    private final AdhesionServices service = new AdhesionServices();
    private final AdhesionRepository memberships = mock(AdhesionRepository.class);
    private final SectionRepository sections = mock(SectionRepository.class);

    @BeforeEach
    void injectRepositories() {
        service.adhesionRepository = memberships;
        service.sectionRepository = sections;
    }

    @Test
    void checksTheActualSectionOfTheMembership() {
        long membershipId = 21L;
        long sectionId = 3L;
        String username = "gestionnaire@example.test";
        Adhesion membership = new Adhesion();
        Activite activity = new Activite();
        activity.setSection(Section.builder().id(sectionId).build());
        membership.setActivite(activity);
        when(memberships.findForUpdate(membershipId)).thenReturn(Optional.of(membership));
        var actor = UsernamePasswordAuthenticationToken.authenticated(username, null,
                List.of(new SimpleGrantedAuthority("ROLE_USER")));
        when(sections.existsByIdAndReferents_Username(5L, username)).thenReturn(true);

        assertThatThrownBy(() -> service.requireMembershipManagement(actor, membershipId))
                .isInstanceOf(AccessDeniedException.class);

        when(sections.existsByIdAndReferents_Username(sectionId, username)).thenReturn(true);
        service.requireMembershipManagement(actor, membershipId);
    }

    @Test
    void refusesToMutatePaymentsFromAnotherMembership() {
        Adhesion membership = new Adhesion();
        Paiement existing = new Paiement();
        existing.setId(41L);
        membership.getPaiements().add(existing);
        when(memberships.findById(21L)).thenReturn(Optional.of(membership));
        Paiement other = new Paiement();
        other.setId(42L);

        assertThatThrownBy(() -> service.savePaiement(21L, other)).isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> service.deletePaiement(21L, 42L)).isInstanceOf(ResponseStatusException.class);
        assertThat(membership.getPaiements()).containsExactly(existing);
    }
}
