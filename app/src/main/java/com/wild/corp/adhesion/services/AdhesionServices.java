package com.wild.corp.adhesion.services;


import com.wild.corp.adhesion.models.*;
import com.wild.corp.adhesion.models.resources.AdherentLite;
import com.wild.corp.adhesion.repository.AdhesionRepository;
import com.wild.corp.adhesion.repository.NotificationRepository;
import com.wild.corp.adhesion.repository.PaiementRepository;
import com.wild.corp.adhesion.utils.Status;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.JoinType;
import jakarta.transaction.Transactional;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.Principal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import static com.wild.corp.adhesion.utils.Accords.*;
import static java.time.LocalDate.now;

@Slf4j
@Service
public class AdhesionServices {

    @Value("${server.name}")
    private String serverName;

    @Autowired
    AdhesionRepository adhesionRepository;
    @Autowired
    PaiementRepository paiementRepository;
    @Autowired
    PresenceServices presenceServices;
    @Autowired
    NotificationRepository notificationRepository;
    @Autowired
    UserServices userServices;
    @Autowired
    AdherentServices adherentServices;
    @Autowired
    ActiviteServices activiteServices;
    @Autowired
    AccordServices accordServices;
    @Autowired
    EmailService emailService;
    @Autowired
    PdfService pdfService;

    public List<Adhesion> getLiteBySection(String section) {
        String[] sections = section.split("#", 2);

        if (sections.length == 2 && sections[0].equals("activite")) {
            return adhesionRepository.findByActiviteNom(sections[1]).stream()
                    .sorted(Comparator.comparing((Adhesion a) -> a.getAdherent().getNom())
                            .thenComparing(a -> a.getAdherent().getPrenom()))
                    .collect(Collectors.toList());
        } else if (sections.length == 2 && sections[0].equals("groupe")) {
            return adhesionRepository.findAll().stream()
                    .filter(adhesion -> StringUtils.hasText(sections[1])
                            ? Objects.equals(adhesion.getActivite().getGroupeFiltre(), sections[1])
                            : adhesion.getActivite().getGroupeFiltre() == null)
                    .sorted(Comparator.comparing((Adhesion a) -> a.getAdherent().getNom())
                            .thenComparing(a -> a.getAdherent().getPrenom()))
                    .collect(Collectors.toList());
        } else if (sections.length == 2 && sections[0].equals("horaire")) {
            return adhesionRepository.findAll().stream()
                    .filter(adhesion -> adhesion.getActivite().getId().equals(Long.parseLong(sections[1])))
                    .sorted(Comparator.comparing((Adhesion a) -> a.getAdherent().getNom())
                            .thenComparing(a -> a.getAdherent().getPrenom()))
                    .collect(Collectors.toList());
        } else {
            List<Adhesion> adhesions = adhesionRepository.findAll().stream()
                    .sorted(Comparator.comparing((Adhesion a) -> a.getAdherent().getNom())
                            .thenComparing(a -> a.getAdherent().getPrenom()))
                    .collect(Collectors.toList());
            return adhesions;
        }
    }

    public Set<AdhesionLite> reduceAdhesions(Set<Adhesion> adhesions) {
        return adhesions.stream().map(this::reduceAdhesion).collect(Collectors.toSet());
    }

    private AdhesionLite reduceAdhesion(Adhesion adhesion) {
        return AdhesionLite.builder().id(adhesion.getId())
                .tarif(adhesion.getTarif())
                .position(adhesion.getPosition())
                .adherent(AdherentLite.builder()
                        .id(adhesion.getAdherent().getId())
                        .nomPrenom((Objects.equals(adhesion.getAdherent().getNom(), "") ? "zzzz" : adhesion.getAdherent().getNom()) + (Objects.equals(adhesion.getAdherent().getPrenom(), "") ? "zzzz" : adhesion.getAdherent().getPrenom()))
                        .nom(adhesion.getAdherent().getNom())
                        .prenom(adhesion.getAdherent().getPrenom())
                        .naissance(adhesion.getAdherent().getNaissance())
                        .email(Boolean.TRUE.equals(adhesion.getAdherent().getEmailRepresentant()) && adhesion.getAdherent().getRepresentant() != null ? adhesion.getAdherent().getRepresentant().getUser().getUsername() : adhesion.getAdherent().getUser().getUsername())
                        .adresse(adhesion.getAdherent().getAdresse())
                        .derniereVisites(adhesion.getAdherent().getDerniereVisites())
                        .derniereModifs(adhesion.getAdherent().getDerniereModifs())
                        .tribuId(adhesion.getAdherent().getTribu().getUuid())
                        .build())
                .activite(ActiviteLite.builder()
                        .nom(adhesion.getActivite().getNom())
                        .id(adhesion.getActivite().getId())
                        .horaire(adhesion.getActivite().getHoraire())
                        .groupe(adhesion.getActivite().getGroupe())
                        .build())
                .accords(adhesion.getAccords())
                .paiements(adhesion.getPaiements())
                .dateAjoutPanier(adhesion.getDateAjoutPanier())
                .dateChangementStatut(adhesion.getDateChangementStatut())
                .remarqueSecretariat(adhesion.getRemarqueSecretariat())
                .flag(adhesion.getFlag())
                .validDocumentSecretariat(adhesion.getValidDocumentSecretariat())
                .validPaiementSecretariat(adhesion.getValidPaiementSecretariat())
                .statutActuel(adhesion.getStatutActuel())
                .derniereVisites(adhesion.getDerniereVisites())
                .derniereModifs(adhesion.getDerniereModifs())
                .dejaLicencie(adhesion.getDejaLicencie())
                .build();
    }

    public List<String> getStatuses() {
        LinkedHashSet<String> statuses = Arrays.stream(Status.values())
                .map(value -> value.label)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        statuses.addAll(adhesionRepository.findDistinctStatuses());
        return List.copyOf(statuses);
    }

    public List<AdhesionLite> getAllLite() {
        List<Adhesion> adhesions = adhesionRepository.findAll();

        return adhesions.stream().map(adhesion -> reduceAdhesion(adhesion)).toList();
    }

    public Page<AdhesionLite> getAllLite(String section, String search, String status,
                                         Boolean paymentValidated, Boolean documentsValidated,
                                         Boolean flagged, Pageable pageable) {
        Specification<Adhesion> specification = (root, query, criteriaBuilder) -> criteriaBuilder.conjunction();
        String[] sections = section.split("#", 2);

        if (sections.length == 2 && sections[0].equals("activite")) {
            specification = specification.and((root, query, criteriaBuilder) ->
                    criteriaBuilder.equal(root.get("activite").get("nom"), sections[1]));
        } else if (sections.length == 2 && sections[0].equals("groupe")) {
            specification = specification.and((root, query, criteriaBuilder) -> StringUtils.hasText(sections[1])
                    ? criteriaBuilder.equal(root.get("activite").get("groupeFiltre"), sections[1])
                    : criteriaBuilder.isNull(root.get("activite").get("groupeFiltre")));
        } else if (sections.length == 2 && sections[0].equals("horaire")) {
            Long activiteId = Long.parseLong(sections[1]);
            specification = specification.and((root, query, criteriaBuilder) ->
                    criteriaBuilder.equal(root.get("activite").get("id"), activiteId));
        }

        if (StringUtils.hasText(search)) {
            String searchPattern = toLikePattern(search);
            specification = specification.and((root, query, criteriaBuilder) -> {
                Join<Adhesion, Adherent> adherent = root.join("adherent", JoinType.LEFT);
                Join<Adherent, User> user = adherent.join("user", JoinType.LEFT);
                Join<Adherent, Adherent> representant = adherent.join("representant", JoinType.LEFT);
                Join<Adherent, User> representantUser = representant.join("user", JoinType.LEFT);

                var fullName = criteriaBuilder.lower(criteriaBuilder.concat(
                        criteriaBuilder.concat(adherent.<String>get("nom"), " "),
                        adherent.<String>get("prenom")));

                return criteriaBuilder.or(
                        criteriaBuilder.like(criteriaBuilder.lower(adherent.get("nom")), searchPattern, '\\'),
                        criteriaBuilder.like(criteriaBuilder.lower(adherent.get("prenom")), searchPattern, '\\'),
                        criteriaBuilder.like(fullName, searchPattern, '\\'),
                        criteriaBuilder.like(criteriaBuilder.lower(user.get("username")), searchPattern, '\\'),
                        criteriaBuilder.like(criteriaBuilder.lower(representantUser.get("username")), searchPattern, '\\'),
                        criteriaBuilder.like(criteriaBuilder.lower(adherent.get("adresse")), searchPattern, '\\'),
                        criteriaBuilder.like(criteriaBuilder.lower(adherent.get("ville")), searchPattern, '\\')
                );
            });
        }

        if (StringUtils.hasText(status)) {
            specification = specification.and((root, query, criteriaBuilder) ->
                    criteriaBuilder.equal(root.get("statutActuel"), status));
        }
        if (paymentValidated != null) {
            specification = specification.and((root, query, criteriaBuilder) ->
                    criteriaBuilder.equal(root.get("validPaiementSecretariat"), paymentValidated));
        }
        if (documentsValidated != null) {
            specification = specification.and((root, query, criteriaBuilder) ->
                    criteriaBuilder.equal(root.get("validDocumentSecretariat"), documentsValidated));
        }
        if (flagged != null) {
            specification = specification.and((root, query, criteriaBuilder) ->
                    criteriaBuilder.equal(root.get("flag"), flagged));
        }

        return adhesionRepository.findAll(specification, pageable).map(this::reduceAdhesion);
    }

    private String toLikePattern(String value) {
        String escapedValue = value.trim().toLowerCase(Locale.ROOT)
                .replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_");
        return "%" + escapedValue + "%";
    }


    @Transactional
    public void deleteSurclassement(Long adhesionId) {
        changerSurclassement(adhesionId, null);
    }

    @Value("${image-storage-dir}")
    private Path imageStorageDir;

    @Transactional
    public Adhesion saveSurclassement(Long adhesionId, Long surClassementId) throws IOException {
        return changerSurclassement(adhesionId, surClassementId);
    }

    private Adhesion changerSurclassement(Long adhesionId, Long surClassementId) {
        Adhesion adhesion = adhesionRepository.findByIdForUpdate(adhesionId).orElseThrow();
        Activite precedent = adhesion.getSurClassement();
        verrouillerActivites(idActivite(adhesion.getActivite()), idActivite(precedent), surClassementId);
        Activite nouveau = surClassementId == null ? null : activiteServices.getById(surClassementId);
        if (precedent != null) {
            precedent.getSousClassement().remove(adhesion);
        }
        adhesion.setSurClassement(nouveau);
        if (nouveau != null) {
            nouveau.getSousClassement().add(adhesion);
        }
        presenceServices.actualiserPresencesApresChangementActivite(adhesion);
        return adhesion;
    }

    public void deletePaiement(Long adhesionId, Long paiementId) {
        Adhesion adhesion = adhesionRepository.findById(adhesionId).get();
        adhesion.getPaiements().remove(paiementRepository.findById(paiementId).get());

        paiementRepository.deleteById(paiementId);
    }

    public Adhesion savePaiement(Long adhesionId, Paiement paiement) {
        Adhesion adhesion = adhesionRepository.findById(adhesionId).get();

        List<Paiement> paiements = adhesion.getPaiements();
        if (paiements.contains(paiement)) {
            paiements.stream().filter(paiement1 -> paiement1.getId().equals(paiement.getId()))
                    .forEach(paiement1 -> {
                                paiement1.setTypeReglement(paiement.getTypeReglement());
                                paiement1.setMontant(paiement.getMontant());
                                paiement1.setDateReglement(paiement.getDateReglement());
                            }
                    );

        } else {
            paiement.setDateReglement(now());
            paiement.setTypeReglement("HelloAsso");
            paiement.setMontant(adhesion.getActivite().getTarif());
            paiements.add(paiement);
        }

        return adhesionRepository.save(adhesion);
    }


    public List<Adhesion> getAll() {
        List<Adhesion> adhesions = adhesionRepository.findAll();

        return adhesions;
    }


    public Adhesion updateDejaLicencie(boolean dejaLicencie, Long adhesionId) {
        Adhesion dataAdhesion = adhesionRepository.findById(adhesionId).get();
        dataAdhesion.setDejaLicencie(dejaLicencie);
        adhesionRepository.save(dataAdhesion);
        return dataAdhesion;
    }

    @Transactional
    public Adhesion validation(List<Accord> accords, Long adhesionId) {
        Adhesion dataAdhesion = adhesionRepository.findByIdForUpdate(adhesionId).orElseThrow();

        accords.forEach(accord -> {
            Accord selectedAccord = dataAdhesion.getAccords().stream().filter(accordDB -> accordDB.getId().equals(accord.getId())).findFirst().get();
            selectedAccord.setDatePassage(LocalDate.now());
            selectedAccord.setValide(accord.getValide());
            selectedAccord.setRefus(accord.getRefus());
            selectedAccord.setEtat(accord.getEtat());
        });

        return choisirStatut(dataAdhesion, Status.ATTENTE_SECRETARIAT.label);
    }

    @Transactional
    public Adhesion update(Adhesion frontAdhesion) {
        Adhesion dataAdhesion = adhesionRepository.findByIdForUpdate(frontAdhesion.getId()).orElseThrow();

        Accord frontaccordImage = frontAdhesion.getAccords().stream().filter(accord -> "ReglementInterieur".equals(accord.getNom())).findFirst().get();
        Accord dataaccordImage = dataAdhesion.getAccords().stream().filter(accord -> "ReglementInterieur".equals(accord.getNom())).findFirst().get();
        dataaccordImage.setEtat(frontaccordImage.getEtat());
        dataaccordImage.setDatePassage(LocalDate.now());

        if (frontAdhesion.getAccords().stream().anyMatch(accord -> "AttestationSante".equals(accord.getNom()))) {
            Accord frontaccordAS = frontAdhesion.getAccords().stream().filter(accord -> "AttestationSante".equals(accord.getNom())).findFirst().get();
            Accord dataaccordAS = dataAdhesion.getAccords().stream().filter(accord -> "AttestationSante".equals(accord.getNom())).findFirst().get();
            dataaccordAS.setEtat(frontaccordAS.getEtat());
            dataaccordAS.setDatePassage(LocalDate.now());
        }

        if (frontAdhesion.getAccords().stream().anyMatch(accord -> "VieClub".equals(accord.getNom()))) {
            Accord frontaccordVC = frontAdhesion.getAccords().stream().filter(accord -> "VieClub".equals(accord.getNom())).findFirst().get();
            Accord dataaccordVC = dataAdhesion.getAccords().stream().filter(accord -> "VieClub".equals(accord.getNom())).findFirst().get();
            dataaccordVC.setEtat(frontaccordVC.getEtat());
            dataaccordVC.setDatePassage(LocalDate.now());
        }

        if (frontAdhesion.getAccords().stream().anyMatch(accord -> "AutorisationParentale".equals(accord.getNom()))) {
            Accord frontaccordAP = frontAdhesion.getAccords().stream().filter(accord -> "AutorisationParentale".equals(accord.getNom())).findFirst().get();
            Accord dataaccordAP = dataAdhesion.getAccords().stream().filter(accord -> "AutorisationParentale".equals(accord.getNom())).findFirst().get();
            dataaccordAP.setEtat(frontaccordAP.getEtat());
            dataaccordAP.setDatePassage(LocalDate.now());
        }

        if (frontAdhesion.getAccords().stream().anyMatch(accord -> "PriseEnCharge".equals(accord.getNom()))) {
            Accord frontaccordPC = frontAdhesion.getAccords().stream().filter(accord -> "PriseEnCharge".equals(accord.getNom())).findFirst().get();
            Accord dataaccordPC = dataAdhesion.getAccords().stream().filter(accord -> "PriseEnCharge".equals(accord.getNom())).findFirst().get();
            dataaccordPC.setEtat(frontaccordPC.getEtat());
            dataaccordPC.setDatePassage(LocalDate.now());
        }

        dataAdhesion.setDejaLicencie(frontAdhesion.getDejaLicencie());
        return choisirStatut(dataAdhesion, Status.ATTENTE_SECRETARIAT.label);
    }

    public Adhesion saveUnique(Adhesion adhesion) {
        return adhesionRepository.save(adhesion);
    }

    @Transactional
    public Adhesion save(Principal principal, Long adherentId, Long activiteId) {
        Adherent adherent = adherentServices.getById(adherentId);
        if (!adherentServices.hasValidatedAccords(adherent)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Enregistrez les accords de l'adhérent avant d'ajouter une activité");
        }
        Activite activite = activiteServices.getByIdForUpdate(activiteId);

        boolean dejaLicencie =  adherent.getActivitesNm1().stream().anyMatch(activiteNm1 -> "ALOD_B".equals(activiteNm1.getGroupe()) || activite.getGroupeFiltre().equals(activiteNm1.getGroupeFiltre()));

        Adhesion newAdhesion = new Adhesion();
        newAdhesion.setPosition(0);
        newAdhesion.setRappel(false);
        newAdhesion.setDateAjoutPanier(now());
        newAdhesion.setAdherent(adherent);
        newAdhesion.setActivite(activite);
        newAdhesion.setDejaLicencie(dejaLicencie);
        newAdhesion.setFlag(false);
        newAdhesion.setInscrit(false);
        newAdhesion.setValidDocumentSecretariat(false);
        newAdhesion.setValidPaiementSecretariat(false);


        if(dejaLicencie && activite.isMajoration()){
            newAdhesion.setMajoration(true);
            newAdhesion.setTarif(activite.getTarif()+30);
        }else{
            newAdhesion.setTarif(activite.getTarif());
        }

        if (activite.getAdhesions().stream().filter(adh -> adh.isEnCours() || adh.isValide()).count() >= activite.getNbPlaces()) {
            newAdhesion.setStatutActuel(Status.LISTE_ATTENTE.label);
            Optional<Adhesion> adhesionAttente = activite.getAdhesions().stream().filter(adh -> !adh.isEnCours() && !adh.isValide())
                    .max(Comparator.comparing(Adhesion::getPosition));

            if (adhesionAttente.isPresent()) {
                newAdhesion.setPosition(adhesionAttente.get().getPosition() + 1);
            } else {
                newAdhesion.setPosition(1);
            }
        } else {
            newAdhesion.setStatutActuel(Status.ATTENTE_ADHERENT.label);
        }


        if (adherent.getTribu().getAdherents().stream().filter(adh -> adh.getUser() != null && adh.getUser().getUsername().equals(principal.getName())).toList().isEmpty()) {
            EmailContent mess = new EmailContent();

            mess.getDestinataires().add(Boolean.TRUE.equals(adherent.getEmailRepresentant()) && adherent.getRepresentant() != null ? adherent.getRepresentant().getUser().getUsername() : adherent.getUser().getUsername());
            mess.setSubject("Nouvelle activitée a valider");
            mess.setText("Bonjour,<br>" +
                    "Vous pouvez dès maintenant valider votre nouvelle adhésion au " + activite.getNom() + "<br><br>" +
                    "Cordialement,<br>" +
                    "l'équipe de l'ALOD<br>" +
                    "<a href=\"https://" + serverName + "\">" + serverName + "</a>");
            emailService.sendMessage(mess);
        }

        newAdhesion = adhesionRepository.save(newAdhesion);
        presenceServices.fillPresences(newAdhesion);
        newAdhesion.getAccords().add(accordServices.createAccord(REGLEMENT_INTERIEUR, null, newAdhesion));

        if (activite.isCertificatMedical() && activite.getDureeVieCertif() > 1) {
            newAdhesion.getAccords().add(accordServices.createAccord(ATTESTATION_SANTE, null, newAdhesion));
        }

        if (activite.isVieClub()) {
            newAdhesion.getAccords().add(accordServices.createAccord(VIE_CLUB, null, newAdhesion));
        }
        if (activite.isCharteAmicale()) {
            newAdhesion.getAccords().add(accordServices.createAccord(AMICALE, null, newAdhesion));
        }


        if (activite.isAutorisationParentale() && newAdhesion.getAdherent().getMineur()) {
            newAdhesion.getAccords().add(accordServices.createAccord(AUTORISATION_PARENTALE, null, newAdhesion));
        }

        if (activite.isPriseEnCharge() && newAdhesion.getAdherent().getMineur()) {
            newAdhesion.getAccords().add(accordServices.createAccord(PRISE_EN_CHARGE, null, newAdhesion));
        }
        return newAdhesion;
    }

    public Adhesion updateDocumentsSecretariat(Long adhesionId, Boolean statut) {
        Adhesion adhesion = adhesionRepository.findById(adhesionId).get();
        adhesion.setValidDocumentSecretariat(statut);
        return adhesionRepository.save(adhesion);
    }

    public Adhesion updatePaiementSecretariat(Long adhesionId, Boolean statut) {
        Adhesion adhesion = adhesionRepository.findById(adhesionId).get();

        adhesion.setValidPaiementSecretariat(statut);
        return adhesionRepository.save(adhesion);
    }

    public Adhesion updateFlag(Long adhesionId, Boolean statut) {
        Adhesion adhesion = adhesionRepository.findById(adhesionId).get();
        adhesion.setFlag(statut);
        return adhesionRepository.save(adhesion);
    }

    public Adhesion enregistrerRemarque(Long adhesionId, String remarqueSecretariat) {
        Adhesion adhesion = adhesionRepository.findById(adhesionId).get();
        adhesion.setRemarqueSecretariat(remarqueSecretariat);
        return adhesionRepository.save(adhesion);
    }

    @Transactional
    public Adhesion choisirStatut(Long adhesionId, String nouveauStatut) {
        return choisirStatut(adhesionRepository.findByIdForUpdate(adhesionId).orElseThrow(), nouveauStatut);
    }

    private Adhesion choisirStatut(Adhesion adhesion, String nouveauStatut) {
        verrouillerActivites(idActivite(adhesion.getActivite()), idActivite(adhesion.getSurClassement()));
        boolean adhesionReactivee = !PresenceServices.doitAvoirDesPresences(adhesion.getStatutActuel())
                && PresenceServices.doitAvoirDesPresences(nouveauStatut);

        if (Status.LICENCE_T.label.equals(nouveauStatut) && !Status.LICENCE_T.label.equals(adhesion.getStatutActuel())) {
            adhesion.setValidPaiementSecretariat(true);
            adhesion.setValidDocumentSecretariat(true);
            adhesion.getAccords().clear();
            adhesion.setInscrit(true);
        }


        boolean validationFinale = !Objects.equals(nouveauStatut, adhesion.getStatutActuel())
                && (Status.VALIDEE.label.equals(nouveauStatut) || Status.LICENCE_GENEREE.label.equals(nouveauStatut));
        if (validationFinale) {
            adhesion.setInscrit(true);
            adhesion.setStatutActuel(nouveauStatut);
            adhesion.setDateChangementStatut(now());
            presenceServices.fillPresences(adhesion);

            byte[] attestation = pdfService.generateSynthese(adhesion.getAdherent());
            Path prePath = this.imageStorageDir.resolve(String.valueOf(adhesion.getAdherent().getId()));
            try {
                if (!Files.exists(prePath)) {
                    Files.createDirectories(prePath);
                }
                final Path targetPath = prePath.resolve("Attestation_ALOD_" + adhesion.getAdherent().getPrenom() + "_" + adhesion.getAdherent().getNom() + ".pdf");
                try (InputStream in = new ByteArrayInputStream(attestation)) {
                    try (OutputStream out = Files.newOutputStream(targetPath, StandardOpenOption.CREATE)) {
                        in.transferTo(out);
                        log.error("Succes " + in);
                    }
                }
            } catch (IOException e) {
                throw new RuntimeException(e);
            }


            emailService.sendAutoMail(adhesion, "Sujet_Mail_Validation", "Corp_Mail_Validation", true);
        } else if (!Status.VALIDEE.label.equals(nouveauStatut) || !Status.LICENCE_GENEREE.label.equals(nouveauStatut)) {
            adhesion.setInscrit(false);
        }
        if (Status.ATTENTE_ADHERENT.label.equals(nouveauStatut) && Status.LISTE_ATTENTE.label.equals(adhesion.getStatutActuel())) {
            adhesion.setDateAjoutPanier(now());
            emailService.sendAutoMail(adhesion, "Sujet_Mail_Reactivation", "Corp_Mail_Reactivation", false);
        }

        boolean adhesionAnnulee = Status.ANNULEE.label.equals(nouveauStatut);
        if (adhesionAnnulee && !Status.ANNULEE.label.equals(adhesion.getStatutActuel())) {
            emailService.sendAutoMail(adhesion, "Sujet_Mail_Annulation_Manuelle", "Corp_Mail_Annulation_Manuelle", false);
        }

        adhesion.setStatutActuel(nouveauStatut);
        adhesion.setDateChangementStatut(now());
        if (adhesionAnnulee) {
            presenceServices.supprimerPresencesAVenir(adhesion);
        } else if (adhesionReactivee && !validationFinale) {
            presenceServices.fillPresences(adhesion);
        }
        return adhesion;
    }


    @Transactional
    public Activite changeActivite(Long adhesionId, Long activiteId) {
        Adhesion inscription = adhesionRepository.findByIdForUpdate(adhesionId).orElseThrow();
        Activite ancienneActivite = inscription.getActivite();
        verrouillerActivites(idActivite(ancienneActivite), idActivite(inscription.getSurClassement()), activiteId);
        Activite activite = activiteServices.getById(activiteId);
        if (!activite.equals(ancienneActivite)) {
            if (ancienneActivite != null) {
                ancienneActivite.getAdhesions().remove(inscription);
            }
            inscription.setActivite(activite);
            activite.getAdhesions().add(inscription);
        }
        presenceServices.actualiserPresencesApresChangementActivite(inscription);
        return activite;
    }

    private void verrouillerActivites(Long... ids) {
        Arrays.stream(ids).filter(Objects::nonNull).distinct().sorted()
                .forEach(activiteServices::getByIdForUpdate);
    }

    private Long idActivite(Activite activite) {
        return activite == null ? null : activite.getId();
    }

    public Adhesion addAccord(Long adhesionId, String nomAccord) {
        Adhesion inscription = adhesionRepository.findById(adhesionId).get();
        if (inscription.getAccords().stream().noneMatch(accord -> nomAccord.equals(accord.getNom()))) {
            inscription.getAccords().add(accordServices.createAccord(nomAccord, null, inscription));
            inscription.setStatutActuel(Status.ATTENTE_ADHERENT.label);
        }

        return adhesionRepository.save(inscription);
    }

    public List<Accord> removeAccord(Long adhesionId, String nomAccord) {
        Adhesion inscription = adhesionRepository.findById(adhesionId).get();
        if (inscription.getAccords().stream().anyMatch(accord -> nomAccord.equals(accord.getNom()))) {
            inscription.getAccords().remove(inscription.getAccords().stream().filter(accord -> nomAccord.equals(accord.getNom())).findFirst().get());
        }

        return adhesionRepository.save(inscription).getAccords();
    }

    public void deleteAdhesion(Long adhesionId) {
        Adhesion adhesion = adhesionRepository.findById(adhesionId).get();

        adhesionRepository.delete(adhesion);
    }

    public Adhesion addModification(String userEmail, Long adhesionId, String raison) {

        User user = userServices.findByEmail(userEmail);
        Adhesion adhesion = adhesionRepository.findById(adhesionId).get();

        Notification nouvelleModif = new Notification();
        nouvelleModif.setDate(LocalDateTime.now());
        nouvelleModif.setUser(user);
        nouvelleModif.setAdhesionModif(adhesion);
        nouvelleModif.setRaison(raison);
        adhesion.getDerniereModifs().add(nouvelleModif);

        adhesionRepository.save(adhesion);

        return addVisite(userEmail, adhesionId);
    }

    public Adhesion addVisite(String userEmail, Long adhesionId) {
        User user = userServices.findByEmail(userEmail);
        Adhesion adhesion = adhesionRepository.findById(adhesionId).get();

        List<Notification> visites = adhesion.getDerniereVisites().stream().filter(notification -> notification.getUser().equals(user)).toList();

        if (visites.isEmpty()) {
            Notification nouvelleVisite = new Notification();
            nouvelleVisite.setDate(LocalDateTime.now());
            nouvelleVisite.setUser(user);
            nouvelleVisite.setAdhesionVisite(adhesion);
            adhesion.getDerniereVisites().add(nouvelleVisite);
        } else {
            visites.forEach(notification -> notification.setDate(LocalDateTime.now()));
        }

        return adhesionRepository.save(adhesion);

    }
}
