package com.wild.corp.adhesion.services;

import liquibase.integration.spring.SpringLiquibase;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseBuilder;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseType;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MaterielMigrationTest {
    @Test
    void preservesOrganiserIdsWhenMigratingRestoredEvents() throws Exception {
        var source = new EmbeddedDatabaseBuilder().generateUniqueName(true)
                .setType(EmbeddedDatabaseType.H2).build();
        try {
            var jdbc = new JdbcTemplate(source);
            jdbc.execute("""
                    CREATE TABLE evenement_materiel (
                        id bigint PRIMARY KEY,
                        organisateur varchar(150) NOT NULL,
                        organisateur_id bigint
                    )
                    """);
            jdbc.update("INSERT INTO evenement_materiel VALUES (1, 'Association', 42)");
            var liquibase = new SpringLiquibase();
            liquibase.setDataSource(source);
            liquibase.setChangeLog("classpath:db/changelog/materiel-evenements.xml");

            liquibase.afterPropertiesSet();

            assertThat(jdbc.queryForObject("SELECT organisateur_id FROM evenement_materiel WHERE id = 1", Long.class))
                    .isEqualTo(42L);
            assertThat(jdbc.queryForObject("SELECT organisateur FROM evenement_materiel WHERE id = 1", String.class))
                    .isEqualTo("Association");
            assertThat(jdbc.update("UPDATE evenement_materiel SET organisateur = ? WHERE id = 1", "A".repeat(511)))
                    .isEqualTo(1);
        } finally {
            source.shutdown();
        }
    }

    @Test
    void migratesExistingLoansAndAllowsLinkingThemToEvents() throws Exception {
        var source = new EmbeddedDatabaseBuilder().generateUniqueName(true)
                .setType(EmbeddedDatabaseType.H2).build();
        try {
            var jdbc = new JdbcTemplate(source);
            jdbc.execute("""
                    CREATE TABLE emprunt_materiel (
                        id bigint PRIMARY KEY, hors_service boolean,
                        date_retour timestamp with time zone, date_debut date
                    )
                    """);
            jdbc.execute("CREATE TABLE salle (id bigint PRIMARY KEY)");
            jdbc.update("INSERT INTO emprunt_materiel (id) VALUES (42)");
            var liquibase = new SpringLiquibase();
            liquibase.setDataSource(source);
            liquibase.setChangeLog("classpath:db/changelog/materiel-evenements.xml");

            liquibase.afterPropertiesSet();

            assertThat(jdbc.queryForObject("SELECT evenement_id FROM emprunt_materiel WHERE id = 42", Long.class))
                    .isNull();
            jdbc.update("""
                    INSERT INTO evenement_materiel (nom, description, organisateur, debut, fin)
                    VALUES ('Fête', '', 'Association', TIMESTAMP '2026-12-19 14:00:00', TIMESTAMP '2026-12-19 15:00:00')
                    """);
            Long evenementId = jdbc.queryForObject("SELECT id FROM evenement_materiel", Long.class);
            assertThat(jdbc.queryForObject("SELECT organisateur_id FROM evenement_materiel WHERE id = ?", Long.class, evenementId))
                    .isNull();
            jdbc.update("INSERT INTO emprunt_materiel (id, evenement_id) VALUES (43, ?)", evenementId);
            assertThat(jdbc.queryForObject("SELECT salle_id FROM evenement_materiel WHERE id = ?", Long.class, evenementId))
                    .isNull();
            jdbc.update("INSERT INTO salle (id) VALUES (10)");
            jdbc.update("UPDATE evenement_materiel SET salle_id = 10 WHERE id = ?", evenementId);

            liquibase.afterPropertiesSet();

            assertThat(jdbc.queryForObject("SELECT evenement_id FROM emprunt_materiel WHERE id = 43", Long.class))
                    .isEqualTo(evenementId);
            assertThatThrownBy(() -> jdbc.update("INSERT INTO emprunt_materiel (id, evenement_id) VALUES (44, -1)"))
                    .isInstanceOf(DataIntegrityViolationException.class);
            assertThat(jdbc.queryForObject("SELECT salle_id FROM evenement_materiel WHERE id = ?", Long.class, evenementId))
                    .isEqualTo(10L);
            assertThatThrownBy(() -> jdbc.update("UPDATE evenement_materiel SET salle_id = -1 WHERE id = ?", evenementId))
                    .isInstanceOf(DataIntegrityViolationException.class);
        } finally {
            source.shutdown();
        }
    }
}
