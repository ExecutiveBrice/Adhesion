package com.wild.corp.adhesion.services;

import com.wild.corp.adhesion.models.*;
import com.wild.corp.adhesion.models.resources.*;
import com.wild.corp.adhesion.repository.*;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import java.time.OffsetDateTime;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Stream;

@Service
@Transactional
public class MaterielServices {
    private static final ZoneId PARIS = ZoneId.of("Europe/Paris");
    private static final Set<ERole> ROLES_ORGANISATEUR = Set.of(
            ERole.ROLE_ADMIN, ERole.ROLE_MEMBRECA, ERole.ROLE_SECRETAIRE, ERole.ROLE_LOGISTIQUE, ERole.ROLE_REFERENT);
    private final MaterielRepository materielRepository;
    private final ZonageRepository zonageRepository;
    private final UserRepository userRepository;
    private final EmpruntMaterielRepository empruntRepository;
    private final EvenementMaterielRepository evenementRepository;
    private final SalleRepository salleRepository;
    private final AdherentRepository adherentRepository;

    public MaterielServices(MaterielRepository materielRepository, ZonageRepository zonageRepository,
            UserRepository userRepository, EmpruntMaterielRepository empruntRepository,
            EvenementMaterielRepository evenementRepository, SalleRepository salleRepository,
            AdherentRepository adherentRepository) {
        this.materielRepository = materielRepository;
        this.zonageRepository = zonageRepository;
        this.userRepository = userRepository;
        this.empruntRepository = empruntRepository;
        this.evenementRepository = evenementRepository;
        this.salleRepository = salleRepository;
        this.adherentRepository = adherentRepository;
    }

    public void reprendreReservationsExistantes() {
        empruntRepository.reprendreReservationsExistantes(LocalDate.now(PARIS));
    }

    public List<MaterielResponse> getAll() {
        return materielRepository.findAllByOrderByNomAscIdAsc().stream().map(m -> toResponse(m.getEmprunteurId() == null ? m : materiel(m.getId()))).toList();
    }

    @Transactional(readOnly = true)
    public List<EmpruntCalendrierMaterielResponse> getCalendrier(LocalDate debut, LocalDate fin) {
        if (debut == null || fin == null || fin.isBefore(debut) || !fin.isBefore(debut.plusMonths(2))) {
            throw erreur(HttpStatus.BAD_REQUEST, "La période du calendrier doit être comprise entre un jour et deux mois");
        }
        var empruntsOuverts = new HashMap<Long, List<EmpruntMateriel>>();
        LocalDateTime maintenant = LocalDateTime.now(PARIS);
        return empruntRepository.findForCalendrier(debut.atStartOfDay(PARIS).toOffsetDateTime(), fin,
                fin.plusDays(1).atStartOfDay(PARIS).toOffsetDateTime(),
                debut.atStartOfDay(), fin.plusDays(1).atStartOfDay()).stream()
                .map(e -> {
                    Materiel materiel = e.getMateriel();
                    boolean conflit = e.getEvenement() != null && estOuvert(e) && enConflit(e, materiel,
                            empruntsOuverts.computeIfAbsent(materiel.getId(), id -> ouverts(materiel)), maintenant);
                    return new EmpruntCalendrierMaterielResponse(materiel.getId(), materiel.getNom(),
                            toConfiguration(materiel.getZonage()), toEmpruntResponse(e, conflit));
                }).toList();
    }

    public MaterielResponse create(MaterielRequest request) {
        if (request == null || request.zonageId() == null) {
            throw erreur(HttpStatus.BAD_REQUEST, "Le zonage du matériel est obligatoire");
        }
        String nom = nomValide(request.nom(), 150, "matériel");
        Zonage zonage = zonage(request.zonageId());
        return toResponse(materielRepository.save(Materiel.builder().nom(nom).zonage(zonage)
                .image(ImageMateriel.redimensionner(request.image()))
                .quantiteTotale(quantitePositive(request.quantiteTotale() == null ? 1 : request.quantiteTotale()))
                .quantiteHorsService(Boolean.TRUE.equals(request.horsService()) ? (request.quantiteTotale() == null ? 1 : request.quantiteTotale()) : 0)
                .horsService(Boolean.TRUE.equals(request.horsService())).build()));
    }

    public MaterielResponse update(Long id, MaterielRequest request) {
        if (request == null) throw erreur(HttpStatus.BAD_REQUEST, "Le matériel est obligatoire");
        String nom = nomValide(request.nom(), 150, "matériel");
        if (request.zonageId() == null) throw erreur(HttpStatus.BAD_REQUEST, "Le zonage est obligatoire");
        Zonage zonage = zonage(request.zonageId());
        Materiel materiel = materiel(id);
        int total = quantitePositive(request.quantiteTotale() == null ? materiel.getQuantiteTotale() : request.quantiteTotale());
        if (total < quantiteEmpruntee(materiel) + materiel.getQuantiteHorsService())
            throw erreur(HttpStatus.CONFLICT, "Le stock ne peut pas être inférieur aux quantités empruntées et hors service");
        // Un champ absent conserve la photo ; une chaîne vide la supprime.
        String image = request.image() == null ? materiel.getImage() : ImageMateriel.redimensionner(request.image());
        materiel.setQuantiteTotale(total);
        materiel.setImage(image);
        materiel.setNom(nom);
        materiel.setZonage(zonage);
        return toResponse(materiel);
    }

    public void delete(Long id) {
        Materiel materiel = materiel(id);
        if (quantiteEmpruntee(materiel) > 0) {
            throw erreur(HttpStatus.CONFLICT, "Ce matériel est emprunté : restituez-le avant de le supprimer");
        }
        empruntRepository.deleteAllByMaterielId(id);
        materielRepository.delete(materiel);
    }

    @Transactional(readOnly = true)
    public List<DisponibiliteMaterielResponse> getDisponibilites(LocalDateTime debut, LocalDateTime fin) {
        validerCreneau(debut, fin);
        LocalDateTime maintenant = LocalDateTime.now(PARIS);
        return materielRepository.findAllByOrderByNomAscIdAsc().stream()
                .map(m -> new DisponibiliteMaterielResponse(m.getId(), m.getNom(), m.getZonage().getNom(),
                        (int) Math.max(0, soldeSurCreneau(m, ouverts(m), debut, fin, maintenant))))
                .toList();
    }

    public List<MaterielResponse> creerEvenement(EvenementMaterielRequest request, String username) {
        validerCreneau(request.debut(), request.fin());
        String nom = nomValide(request.nom(), 150, "nouvel événement");
        String description = request.description() == null ? "" : request.description().trim();
        if (description.length() > 2000) {
            throw erreur(HttpStatus.BAD_REQUEST, "La description est limitée à 2000 caractères");
        }
        if (request.organisateurId() == null) {
            throw erreur(HttpStatus.BAD_REQUEST, "Sélectionnez un organisateur");
        }
        var organisateur = adherentRepository.findOrganisateursEvenement(request.organisateurId(), null, ROLES_ORGANISATEUR)
                .stream().findFirst().orElseThrow(() -> erreur(HttpStatus.BAD_REQUEST,
                        "Sélectionnez un adhérent autorisé à organiser un événement"));
        List<EvenementMaterielRequest.Reservation> reservations = request.materiels() == null ? List.of() : request.materiels();
        if (reservations.isEmpty() && request.salleId() == null) {
            throw erreur(HttpStatus.BAD_REQUEST, "Sélectionnez une salle ou au moins un matériel");
        }
        Salle salle = request.salleId() == null ? null : salleRepository.findById(request.salleId())
                .orElseThrow(() -> erreur(HttpStatus.BAD_REQUEST, "La salle sélectionnée n’est plus disponible dans le paramétrage"));

        // Les transactions concurrentes verrouillent les références dans le même ordre.
        var quantites = new TreeMap<Long, Integer>();
        for (var ligne : reservations) {
            if (ligne == null || ligne.materielId() == null || ligne.quantite() == null
                    || quantites.putIfAbsent(ligne.materielId(), quantitePositive(ligne.quantite())) != null) {
                throw erreur(HttpStatus.BAD_REQUEST, "Chaque matériel doit apparaître une seule fois avec sa quantité");
            }
        }
        User acteur = utilisateur(username);
        var materiels = quantites.keySet().stream().map(this::materiel).toList();
        OffsetDateTime maintenant = OffsetDateTime.now(PARIS);
        EvenementMateriel evenement = evenementRepository.save(EvenementMateriel.builder().nom(nom)
                .description(description).organisateur(organisateur.nom()).organisateurId(organisateur.id())
                .debut(request.debut()).fin(request.fin())
                .salle(salle).build());
        for (Materiel materiel : materiels) {
            empruntRepository.save(EmpruntMateriel.builder().materiel(materiel).evenement(evenement)
                    .quantite(quantites.get(materiel.getId())).emprunteurId(acteur.getId())
                    .emprunteurNom(nomUtilisateur(acteur)).enregistreParId(acteur.getId()).enregistreParNom(nomUtilisateur(acteur))
                    .dateEmprunt(maintenant.withOffsetSameInstant(ZoneOffset.UTC)).reservation(true)
                    .dateDebut(request.debut().toLocalDate()).dateFinPrevue(request.fin().minusNanos(1).toLocalDate()).build());
        }
        return materiels.stream().map(this::toResponse).toList();
    }

    @Transactional(readOnly = true)
    public boolean estOrganisateurAutorise(String username) {
        return username != null && !adherentRepository.findOrganisateursEvenement(null, username, ROLES_ORGANISATEUR).isEmpty();
    }

    @Transactional(readOnly = true)
    public List<OrganisateurEvenementResponse> getOrganisateursEvenement() {
        return adherentRepository.findOrganisateursEvenement(null, null, ROLES_ORGANISATEUR);
    }

    @Transactional(readOnly = true)
    public List<ReservationSalleCalendrierResponse> getReservationsSalle(LocalDate debut, LocalDate fin) {
        if (fin.isBefore(debut) || !fin.isBefore(debut.plusMonths(2))) {
            throw erreur(HttpStatus.BAD_REQUEST, "La période du calendrier doit être comprise entre un jour et deux mois");
        }
        return evenementRepository.findReservationsSalle(debut.atStartOfDay(), fin.plusDays(1).atStartOfDay());
    }

    private void validerCreneau(LocalDateTime debut, LocalDateTime fin) {
        if (!demiHeureValide(debut) || !demiHeureValide(fin) || !fin.isAfter(debut)) {
            throw erreur(HttpStatus.BAD_REQUEST,
                    "Choisissez des horaires valides à la demi-heure, avec une fin après le début (heure de Paris)");
        }
    }

    private boolean demiHeureValide(LocalDateTime horaire) {
        return horaire != null && horaire.getMinute() % 30 == 0 && horaire.getSecond() == 0 && horaire.getNano() == 0
                && PARIS.getRules().isValidOffset(horaire, horaire.atZone(PARIS).getOffset());
    }

    private long soldeSurCreneau(Materiel materiel, List<EmpruntMateriel> ouverts, LocalDateTime debut,
            LocalDateTime fin, LocalDateTime maintenant) {
        var mouvements = new TreeMap<LocalDateTime, Long>();
        for (EmpruntMateriel emprunt : ouverts) {
            EvenementMateriel evenement = emprunt.getEvenement();
            LocalDateTime debutEmprunt = evenement != null ? evenement.getDebut()
                    : emprunt.getDateDebut() != null ? emprunt.getDateDebut().atStartOfDay()
                    : emprunt.getDateEmprunt().atZoneSameInstant(PARIS).toLocalDateTime();
            LocalDateTime finEmprunt = evenement != null ? evenement.getFin()
                    : emprunt.getDateFinPrevue() == null ? LocalDateTime.MAX
                    : emprunt.getDateFinPrevue().plusDays(1).atStartOfDay();
            if (!estReserve(emprunt, maintenant.toLocalDate()) && !finEmprunt.isAfter(maintenant)) {
                finEmprunt = LocalDateTime.MAX;
            }
            if (debutEmprunt.isBefore(fin) && finEmprunt.isAfter(debut)) {
                long quantite = emprunt.getQuantite() - emprunt.getQuantiteRetournee();
                mouvements.merge(debutEmprunt.isAfter(debut) ? debutEmprunt : debut, quantite, Long::sum);
                mouvements.merge(finEmprunt.isBefore(fin) ? finEmprunt : fin, -quantite, Long::sum);
            }
        }
        long occupe = materiel.getEmprunteurId() == null ? 0 : 1;
        long maximumOccupe = occupe;
        for (long mouvement : mouvements.values()) {
            occupe += mouvement;
            maximumOccupe = Math.max(maximumOccupe, occupe);
        }
        return materiel.getQuantiteTotale() - materiel.getQuantiteHorsService() - maximumOccupe;
    }

    MaterielResponse emprunter(Long id, String username) {
        return emprunter(id, username, null, false);
    }

    MaterielResponse emprunter(Long id, String username, Long emprunteurId, boolean administrateur) {
        return emprunter(id, username, emprunteurId, administrateur, 1);
    }

    MaterielResponse emprunter(Long id, String username, Long emprunteurId, boolean administrateur, Integer quantite) {
        return emprunter(id, username, emprunteurId, administrateur, quantite, null, null);
    }

    MaterielResponse emprunter(Long id, String username, Long emprunteurId, boolean administrateur,
            Integer quantite, LocalDate dateDebut, LocalDate dateFinPrevue) {
        LocalDate aujourdHui = LocalDate.now(PARIS);
        if (dateDebut == null && dateFinPrevue == null) {
            dateDebut = aujourdHui;
            dateFinPrevue = dateDebut.plusDays(1);
        }
        if (dateDebut == null || dateFinPrevue == null || dateFinPrevue.isBefore(dateDebut)) {
            throw erreur(HttpStatus.BAD_REQUEST, "Sélectionnez une période d’emprunt complète avec une fin égale ou postérieure au début");
        }
        Materiel materiel = materiel(id);
        int nombre = quantitePositive(quantite == null ? 1 : quantite);
        boolean reservation = dateDebut.isAfter(aujourdHui);
        int disponible = materiel.getQuantiteTotale() - materiel.getQuantiteHorsService();
        if (!reservation) disponible -= quantiteEmpruntee(materiel);
        if (nombre > disponible)
            throw erreur(HttpStatus.CONFLICT, "Quantité disponible insuffisante");
        User acteur = utilisateur(username);
        if (emprunteurId != null && !administrateur) {
            throw erreur(HttpStatus.FORBIDDEN, "Seul un administrateur peut choisir l’emprunteur");
        }
        User emprunteur = emprunteurId == null ? acteur : userRepository.findById(emprunteurId)
                .orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Membre du CA introuvable"));
        if (administrateur && !emprunteur.getRoles().contains(ERole.ROLE_MEMBRECA)) {
            throw erreur(HttpStatus.BAD_REQUEST, "L’emprunteur sélectionné doit être un membre du conseil d’administration");
        }
        EmpruntMateriel emprunt = EmpruntMateriel.builder().materiel(materiel).quantite(nombre)
                .emprunteurId(emprunteur.getId()).emprunteurNom(nomUtilisateur(emprunteur))
                .dateDebut(dateDebut).dateFinPrevue(dateFinPrevue).reservation(reservation)
                .dateEmprunt(OffsetDateTime.now(ZoneOffset.UTC)).build();
        emprunt.setEnregistreParId(acteur.getId());
        emprunt.setEnregistreParNom(nomUtilisateur(acteur));
        empruntRepository.save(emprunt);
        return toResponse(materiel);
    }

    public MaterielResponse commencerReservation(Long id, Long reservationId, String username, boolean administrateur) {
        Materiel materiel = materiel(id);
        LocalDate aujourdHui = LocalDate.now(PARIS);
        EmpruntMateriel reservation = reservation(materiel, reservationId, username, administrateur, aujourdHui);
        if (reservation.getDateDebut().isAfter(aujourdHui)
                || (reservation.getEvenement() != null && reservation.getEvenement().getDebut().isAfter(LocalDateTime.now(PARIS)))) {
            throw erreur(HttpStatus.CONFLICT, "La réservation peut être utilisée à partir de son début");
        }
        if (reservation.getQuantite() > materiel.getQuantiteTotale() - materiel.getQuantiteHorsService() - quantiteEmpruntee(materiel)) {
            throw erreur(HttpStatus.CONFLICT, "Quantité disponible insuffisante");
        }
        reservation.setReservation(false);
        return toResponse(materiel);
    }

    public MaterielResponse annulerReservation(Long id, Long reservationId, String username, boolean administrateur) {
        Materiel materiel = materiel(id);
        EmpruntMateriel reservation = reservation(materiel, reservationId, username, administrateur, LocalDate.now(PARIS));
        reservation.setDateAnnulation(OffsetDateTime.now(ZoneOffset.UTC));
        return toResponse(materiel);
    }

    private EmpruntMateriel reservation(Materiel materiel, Long reservationId, String username, boolean administrateur,
            LocalDate aujourdHui) {
        User acteur = utilisateur(username);
        EmpruntMateriel reservation = ouverts(materiel).stream()
                .filter(e -> e.getId().equals(reservationId) && estReserve(e, aujourdHui)).findFirst()
                .orElseThrow(() -> erreur(HttpStatus.CONFLICT, "Cette réservation n’est plus disponible"));
        if (!administrateur && !Objects.equals(reservation.getEmprunteurId(), acteur.getId())) {
            throw erreur(HttpStatus.FORBIDDEN, "Seul le membre concerné ou un administrateur peut gérer cette réservation");
        }
        return reservation;
    }

    public MaterielResponse restituer(Long id, String username, boolean administrateur) {
        return restituer(id, username, administrateur, null);
    }

    public MaterielResponse restituer(Long id, String username, boolean administrateur, RetourMaterielRequest request) {
        Materiel materiel = materiel(id);
        User acteur = utilisateur(username);
        List<EmpruntMateriel> ouverts = enCours(materiel);
        EmpruntMateriel emprunt;
        if (request == null || request.empruntId() == null) {
            List<EmpruntMateriel> candidats = ouverts.stream()
                    .filter(e -> administrateur || Objects.equals(e.getEmprunteurId(), acteur.getId())).toList();
            if (!administrateur && candidats.isEmpty() && !ouverts.isEmpty())
                throw erreur(HttpStatus.FORBIDDEN, "Seul l’emprunteur ou un administrateur peut restituer ce matériel");
            if (candidats.size() != 1) throw erreur(HttpStatus.CONFLICT, "Sélectionnez l’emprunt à restituer");
            emprunt = candidats.get(0);
        } else {
            emprunt = ouverts.stream().filter(e -> e.getId().equals(request.empruntId())).findFirst()
                    .orElseThrow(() -> erreur(HttpStatus.CONFLICT, "Emprunt introuvable ou déjà restitué"));
        }
        if (!administrateur && !Objects.equals(emprunt.getEmprunteurId(), acteur.getId()))
            throw erreur(HttpStatus.FORBIDDEN, "Seul l’emprunteur ou un administrateur peut restituer ce matériel");
        int restant = emprunt.getQuantite() - emprunt.getQuantiteRetournee();
        int nombre = quantitePositive(request == null || request.quantite() == null ? restant : request.quantite());
        if (nombre > restant) throw erreur(HttpStatus.CONFLICT, "La quantité dépasse le reste à rendre");
        OffsetDateTime maintenant = OffsetDateTime.now(ZoneOffset.UTC);
        emprunt.setQuantiteRetournee(emprunt.getQuantiteRetournee() + nombre);
        emprunt.getRetours().add(new RetourMateriel(nombre, maintenant, acteur.getId(), nomUtilisateur(acteur)));
        if (nombre == restant) emprunt.setDateRetour(maintenant);
        emprunt.setRapporteParId(acteur.getId());
        emprunt.setRapporteParNom(nomUtilisateur(acteur));
        return toResponse(materiel);
    }

    public MaterielResponse updateHorsService(Long id, HorsServiceRequest request, String username) {
        if (request == null || request.horsService() == null && request.quantiteHorsService() == null) {
            throw erreur(HttpStatus.BAD_REQUEST, "Le statut hors service est obligatoire");
        }
        Materiel materiel = materiel(id);
        int nombre = request.quantiteHorsService() == null ? (Boolean.TRUE.equals(request.horsService()) ? materiel.getQuantiteTotale() : 0) : request.quantiteHorsService();
        if (nombre < 0 || nombre > materiel.getQuantiteTotale() - quantiteEmpruntee(materiel))
            throw erreur(HttpStatus.CONFLICT, "La quantité hors service dépasse le stock non emprunté");
        if (nombre == materiel.getQuantiteHorsService()) return toResponse(materiel);
        String commentaire = request.commentaire() == null ? "" : request.commentaire().trim();
        if (commentaire.isBlank() || commentaire.length() > 2000) {
            throw erreur(HttpStatus.BAD_REQUEST, "Le problème ou la réparation est obligatoire et limité à 2000 caractères");
        }
        User acteur = utilisateur(username);
        empruntRepository.save(EmpruntMateriel.builder().materiel(materiel)
                .horsService(nombre > materiel.getQuantiteHorsService()).quantite(Math.abs(nombre - materiel.getQuantiteHorsService())).commentaire(commentaire).dateEmprunt(OffsetDateTime.now(ZoneOffset.UTC))
                .enregistreParId(acteur.getId()).enregistreParNom(nomUtilisateur(acteur)).build());
        materiel.setQuantiteHorsService(nombre);
        materiel.setHorsService(nombre > 0);
        materiel.setProbleme(nombre > 0 ? commentaire : null);
        return toResponse(materiel);
    }

    @Transactional(readOnly = true)
    public List<MembreCAMaterielResponse> getMembresCA() {
        return userRepository.findAllByRole(ERole.ROLE_MEMBRECA).stream()
                .map(user -> new MembreCAMaterielResponse(user.getId(), nomUtilisateur(user)))
                .sorted(java.util.Comparator.comparing(MembreCAMaterielResponse::nom, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    public List<EmpruntMaterielResponse> getHistorique(Long id) {
        Materiel materiel = materiel(id);
        var historique = empruntRepository.findAllByMaterielIdOrderByDateEmpruntDescIdDesc(id);
        var ouverts = historique.stream().filter(this::estOuvert).toList();
        LocalDateTime maintenant = LocalDateTime.now(PARIS);
        return historique.stream().map(e -> toEmpruntResponse(e, enConflit(e, materiel, ouverts, maintenant))).toList();
    }

    private boolean enConflit(EmpruntMateriel emprunt, Materiel materiel, List<EmpruntMateriel> ouverts,
            LocalDateTime maintenant) {
        EvenementMateriel evenement = emprunt.getEvenement();
        return evenement != null && estOuvert(emprunt)
                && soldeSurCreneau(materiel, ouverts, evenement.getDebut(), evenement.getFin(), maintenant) < 0;
    }

    private EmpruntMaterielResponse toEmpruntResponse(EmpruntMateriel emprunt, boolean conflit) {
        EvenementMateriel evenement = emprunt.getEvenement();
        var evenementResponse = evenement == null ? null : new EvenementMaterielResponse(evenement.getId(),
                evenement.getNom(), evenement.getDescription(), evenement.getOrganisateur(), evenement.getDebut(), evenement.getFin());
        return new EmpruntMaterielResponse(emprunt.getId(), emprunt.getEmprunteurId(), emprunt.getEmprunteurNom(),
                emprunt.getDateEmprunt(), emprunt.getDateRetour(), emprunt.getEnregistreParNom(), emprunt.getRapporteParNom(),
                emprunt.getHorsService(), emprunt.getCommentaire(), emprunt.getQuantite(), emprunt.getQuantiteRetournee(), List.copyOf(emprunt.getRetours()),
                emprunt.getDateDebut(), emprunt.getDateFinPrevue(), emprunt.getReservation(), emprunt.getDateAnnulation(), evenementResponse, conflit);
    }

    private List<EmpruntMateriel> ouverts(Materiel materiel) {
        return empruntRepository.findAllByMaterielIdOrderByDateEmpruntDescIdDesc(materiel.getId()).stream()
                .filter(this::estOuvert).toList();
    }

    private boolean estOuvert(EmpruntMateriel emprunt) {
        return emprunt.getHorsService() == null && emprunt.getDateRetour() == null && emprunt.getDateAnnulation() == null;
    }

    private boolean estReserve(EmpruntMateriel emprunt, LocalDate aujourdHui) {
        if (emprunt.getReservation() != null) return emprunt.getReservation();
        return emprunt.getDateDebut() != null && emprunt.getDateDebut().isAfter(aujourdHui);
    }

    private List<EmpruntMateriel> enCours(Materiel materiel) {
        LocalDate aujourdHui = LocalDate.now(PARIS);
        return ouverts(materiel).stream().filter(e -> !estReserve(e, aujourdHui)).toList();
    }

    private int quantiteEmpruntee(Materiel materiel) {
        return enCours(materiel).stream().mapToInt(e -> e.getQuantite() - e.getQuantiteRetournee()).sum();
    }

    private int quantitePositive(int quantite) {
        if (quantite < 1) throw erreur(HttpStatus.BAD_REQUEST, "La quantité doit être un entier positif");
        return quantite;
    }

    private EmpruntMateriel nouvelEmprunt(Materiel materiel) {
        return EmpruntMateriel.builder().materiel(materiel).emprunteurId(materiel.getEmprunteurId())
                .emprunteurNom(materiel.getEmprunteurNom()).dateEmprunt(materiel.getDateEmprunt()).build();
    }

    private String nomUtilisateur(User user) {
        String nom = user.getAdherent() == null ? "" : Stream.of(user.getAdherent().getPrenom(), user.getAdherent().getNom())
                .filter(Objects::nonNull).map(String::trim).filter(s -> !s.isBlank())
                .collect(java.util.stream.Collectors.joining(" "));
        return nom.isBlank() ? user.getUsername() : nom;
    }

    @Transactional(readOnly = true)
    public List<ZonageConfiguration> getZonages() {
        return zonageRepository.findAllByOrderByNomAscIdAsc().stream().map(this::toConfiguration).toList();
    }

    public ZonageConfiguration createZonage(ZonageConfiguration request) {
        ZonageConfiguration configuration = normaliser(request);
        return toConfiguration(zonageRepository.save(Zonage.builder()
                .nom(configuration.nom()).couleur(configuration.couleur()).build()));
    }

    public ZonageConfiguration updateZonage(Long id, ZonageConfiguration request) {
        ZonageConfiguration configuration = normaliser(request);
        Zonage zonage = zonage(id);
        zonage.setNom(configuration.nom());
        zonage.setCouleur(configuration.couleur());
        return toConfiguration(zonage);
    }

    public void deleteZonage(Long id) {
        Zonage zonage = zonage(id);
        if (materielRepository.existsByZonageId(id)) {
            throw erreur(HttpStatus.CONFLICT, "Ce zonage contient du matériel et ne peut pas être supprimé");
        }
        zonageRepository.delete(zonage);
    }

    private ZonageConfiguration normaliser(ZonageConfiguration request) {
        if (request == null) throw erreur(HttpStatus.BAD_REQUEST, "Le zonage est obligatoire");
        String nom = nomValide(request.nom(), 100, "zonage");
        if (request.couleur() == null || !request.couleur().matches("#[0-9a-fA-F]{6}")) {
            throw erreur(HttpStatus.BAD_REQUEST, "La couleur doit être au format hexadécimal (#RRGGBB)");
        }
        return new ZonageConfiguration(null, nom, request.couleur().toUpperCase(Locale.ROOT));
    }

    private String nomValide(String valeur, int limite, String objet) {
        String nom = valeur == null ? "" : valeur.trim();
        if (nom.isBlank() || nom.length() > limite) {
            throw erreur(HttpStatus.BAD_REQUEST, "Le nom du " + objet + " est obligatoire et limité à " + limite + " caractères");
        }
        return nom;
    }

    private Zonage zonage(Long id) {
        return zonageRepository.findByIdForUpdate(id)
                .orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Zonage introuvable"));
    }

    private Materiel materiel(Long id) {
        Materiel materiel = materielRepository.findByIdForUpdate(id)
                .orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Matériel introuvable"));
        migrerAncienEmprunt(materiel);
        return materiel;
    }

    private User utilisateur(String username) {
        return userRepository.findByUsername(username)
                .orElseThrow(() -> erreur(HttpStatus.UNAUTHORIZED, "Utilisateur introuvable"));
    }

    private ZonageConfiguration toConfiguration(Zonage zonage) {
        return new ZonageConfiguration(zonage.getId(), zonage.getNom(), zonage.getCouleur());
    }

    private void migrerAncienEmprunt(Materiel materiel) {
        if (materiel.getEmprunteurId() != null) {
            if (enCours(materiel).isEmpty()) empruntRepository.save(nouvelEmprunt(materiel));
            materiel.setEmprunteurId(null);
            materiel.setEmprunteurNom(null);
            materiel.setDateEmprunt(null);
        }
    }

    private MaterielResponse toResponse(Materiel materiel) {
        LocalDateTime maintenant = LocalDateTime.now(PARIS);
        LocalDate aujourdHui = maintenant.toLocalDate();
        List<EmpruntMateriel> ouverts = ouverts(materiel);
        List<EmpruntMateriel> enCours = ouverts.stream().filter(e -> !estReserve(e, aujourdHui)).toList();
        int empruntee = enCours.stream().mapToInt(e -> e.getQuantite() - e.getQuantiteRetournee()).sum();
        EmpruntMateriel premier = enCours.isEmpty() ? null : enCours.getFirst();
        return new MaterielResponse(materiel.getId(), materiel.getNom(), toConfiguration(materiel.getZonage()),
                premier == null ? null : premier.getEmprunteurId(), premier == null ? null : premier.getEmprunteurNom(),
                premier == null ? null : premier.getDateEmprunt(), materiel.getQuantiteHorsService() > 0, materiel.getProbleme(),
                materiel.getQuantiteTotale(), materiel.getQuantiteHorsService(), empruntee,
                Math.max(0, materiel.getQuantiteTotale() - materiel.getQuantiteHorsService() - empruntee),
                ouverts.stream().map(e -> toEmpruntResponse(e, enConflit(e, materiel, ouverts, maintenant))).toList(),
                materiel.getImage());
    }

    private ResponseStatusException erreur(HttpStatus statut, String message) {
        return new ResponseStatusException(statut, message);
    }
}
