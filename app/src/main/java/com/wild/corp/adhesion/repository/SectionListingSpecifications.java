package com.wild.corp.adhesion.repository;

import com.wild.corp.adhesion.models.Adherent;
import com.wild.corp.adhesion.models.Adhesion;
import com.wild.corp.adhesion.models.Activite;
import com.wild.corp.adhesion.models.Equipe;
import org.springframework.data.jpa.domain.Specification;

import jakarta.persistence.criteria.Predicate;
import java.util.ArrayList;
import java.util.Set;

/** Filters activities, memberships and members by their relation to sections. */
public final class SectionListingSpecifications {
    private SectionListingSpecifications() { }

    public static Specification<Adhesion> adhesions(Set<Long> sectionIds) {
        return (root, query, builder) -> root.get("activite").get("section").get("id").in(sectionIds);
    }

    public static Specification<Activite> activites(Set<Long> sectionIds) {
        return (root, query, builder) -> root.get("section").get("id").in(sectionIds);
    }

    public static Specification<Activite> activitesEncadrees(String username) {
        return (root, query, builder) -> {
            var staff = query.subquery(Long.class);
            var team = staff.from(Equipe.class);
            var coach = team.join("encadrants");
            staff.select(team.get("id"));
            staff.where(builder.equal(team.get("activite"), root),
                    builder.isFalse(team.get("archivee")),
                    builder.equal(coach.get("user").get("username"), username));
            return builder.exists(staff);
        };
    }

    public static Specification<Adherent> adherents(Set<Long> sectionIds, String activitySearchPattern) {
        return (root, query, builder) -> {
            var membership = query.subquery(Long.class);
            var adhesion = membership.from(Adhesion.class);
            var activite = adhesion.join("activite");
            var predicates = new ArrayList<Predicate>();
            predicates.add(builder.equal(adhesion.get("adherent"), root));
            if (!sectionIds.isEmpty()) {
                predicates.add(activite.get("section").get("id").in(sectionIds));
            }
            if (activitySearchPattern != null) {
                predicates.add(builder.like(builder.lower(activite.get("nom")), activitySearchPattern));
            }
            membership.select(adhesion.get("id"));
            membership.where(predicates.toArray(Predicate[]::new));
            return builder.exists(membership);
        };
    }
}
