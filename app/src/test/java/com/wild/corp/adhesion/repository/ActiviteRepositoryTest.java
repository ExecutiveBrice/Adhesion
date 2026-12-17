package com.wild.corp.adhesion.repository;

import com.wild.corp.adhesion.models.Activite;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.test.context.ContextConfiguration;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest(properties = "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect")
@ContextConfiguration(classes = NewsletterHistoryRepositoryTest.JpaApplication.class)
class ActiviteRepositoryTest {

    @Autowired
    private ActiviteRepository activites;

    @Test
    void returnsDistinctNonBlankNamesInOrder() {
        activites.saveAllAndFlush(List.of(
                activite("Yoga"), activite("Pilates"), activite("Yoga"), activite("   "), activite(null)));

        assertThat(activites.findNomsDistincts()).containsExactly("Pilates", "Yoga");
    }

    private Activite activite(String nom) {
        Activite activite = new Activite();
        activite.setNom(nom);
        return activite;
    }
}
