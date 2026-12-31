package com.wild.corp.adhesion.services;


import com.wild.corp.adhesion.models.*;
import com.wild.corp.adhesion.models.resources.AdherentExport;
import com.wild.corp.adhesion.models.resources.AdherentFlat;
import com.wild.corp.adhesion.models.resources.AdherentLite;
import com.wild.corp.adhesion.models.resources.Groupe;
import com.wild.corp.adhesion.repository.AdherentRepository;
import com.wild.corp.adhesion.repository.AdhesionRepository;
import com.wild.corp.adhesion.repository.NotificationRepository;
import com.wild.corp.adhesion.repository.SectionRepository;
import com.wild.corp.adhesion.repository.SectionListingSpecifications;
import jakarta.transaction.Transactional;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Predicate;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

import static com.wild.corp.adhesion.models.ERole.*;
import static com.wild.corp.adhesion.utils.Accords.DROIT_IMAGE;
import static com.wild.corp.adhesion.utils.Accords.RGPD;


@Service
@Slf4j
@Transactional
public class AdherentServices {

    @Value("${adhesion.frontend.base-url:http://localhost:4200}")
    private String frontendBaseUrl = "http://localhost:4200";

    @Autowired
    NotificationRepository notificationRepository;
    @Autowired
    AdherentRepository adherentRepository;
    @Autowired
    SectionRepository sectionRepository;
    @Autowired
    AdhesionRepository adhesionRepository;
    @Autowired
    AccordServices accordServices;
    @Autowired
    AdhesionServices adhesionServices;
    @Autowired
    ActiviteServices activiteServices;
    @Autowired
    UserServices userServices;
    @Autowired
    TribuServices tribuServices;


    public void findByGroup(List<Groupe> maillingListe, List<String> mailling) {
        log.info("findByGroup Role");
        maillingListe.forEach(groupe -> {
            if (groupe.getNom().equals("role")) {
                groupe.getHoraires().forEach(horaire -> {
                    if (horaire.getChecked()) {
                        mailling.addAll(adherentRepository.findByUserRole(ERole.valueOf(horaire.getRole())).stream().map(adherent -> {
                                    return Boolean.TRUE.equals(adherent.getEmailRepresentant()) && adherent.getRepresentant() != null ? adherent.getRepresentant().getUser().getUsername() : adherent.getUser().getUsername();
                                }).filter(Objects::nonNull)
                                .collect(Collectors.toSet()));

                    }
                });
                return;
            }

            if( groupe.getNm1()){
                if (groupe.getChecked() ) {
                    log.info("findByGroup Activite {}", groupe.getNom());
                    mailling.addAll(activiteServices.findNm1ByNom(groupe.getNom()).stream().map(activite -> activite.getAdherent().getRepresentant() != null ? activite.getAdherent().getRepresentant().getUser().getUsername() : activite.getAdherent().getUser().getUsername())
                            .collect(Collectors.toSet()));

                } else {
                    groupe.getHoraires().forEach(horaire -> {
                        if (horaire.getChecked()) {
                            log.info("findByGroup Horaire {}", horaire.getNom());
                            mailling.addAll(activiteServices.getNm1ById(horaire.getId()).stream().map(adhesion -> {
                                        return Boolean.TRUE.equals(adhesion.getAdherent().getEmailRepresentant()) && adhesion.getAdherent().getRepresentant() != null ? adhesion.getAdherent().getRepresentant().getUser().getUsername() : adhesion.getAdherent().getUser().getUsername();
                                    }).filter(Objects::nonNull)
                                    .collect(Collectors.toSet()));
                        }
                    });
                }
            }else {
                if (groupe.getChecked() ) {
                    log.info("findByGroup Activite {}", groupe.getNom());
                    mailling.addAll(activiteServices.findByNom(groupe.getNom()).stream().flatMap(activite -> activite.getAdhesions().stream().map(adhesion -> {
                                return Boolean.TRUE.equals(adhesion.getAdherent().getEmailRepresentant()) && adhesion.getAdherent().getRepresentant() != null ? adhesion.getAdherent().getRepresentant().getUser().getUsername() : adhesion.getAdherent().getUser().getUsername();
                            }).filter(Objects::nonNull))
                            .collect(Collectors.toSet()));

                } else {
                    groupe.getHoraires().forEach(horaire -> {
                        if (horaire.getChecked()) {
                            log.info("findByGroup Horaire {}", horaire.getNom());
                            mailling.addAll(activiteServices.getById(horaire.getId()).getAdhesions().stream().map(adhesion -> {
                                        return Boolean.TRUE.equals(adhesion.getAdherent().getEmailRepresentant()) && adhesion.getAdherent().getRepresentant() != null ? adhesion.getAdherent().getRepresentant().getUser().getUsername() : adhesion.getAdherent().getUser().getUsername();
                                    }).filter(Objects::nonNull)
                                    .collect(Collectors.toSet()));
                        }
                    });
                }
            }
        });

    }

    public AdherentLite changeTribu(Long referentId, Long adherentId) {
        Adherent adherentReferent = adherentRepository.findById(referentId).get();
        Adherent adherentCible = adherentRepository.findById(adherentId).get();

        adherentCible.setTribu(adherentReferent.getTribu());

        adherentRepository.save(adherentCible);
        return reduceAdherent(adherentCible);
    }


    /** Returns true when the assignment grants access to profile fields only. */
    public boolean prepareProfileUpdate(Authentication actor, AdherentLite profile) {
        if (actor.getAuthorities().stream().anyMatch(authority ->
                Set.of("ROLE_ADMIN", "ROLE_MEMBRECA").contains(authority.getAuthority()))) {
            return false;
        }
        String username = actor.getName();
        Long adherentId = profile.getId();
        if (adherentId != null) {
            if (belongsToHousehold(adherentId, username)) {
                return false;
            }
            if (sectionRepository.existsByReferents_Username(username)) {
                // L’édition d’une fiche ne permet pas de signer les accords d’un autre adhérent.
                profile.setAccords(null);
                return true;
            }
        } else if (profile.getTribuId() != null
                && adherentRepository.existsByTribu_UuidAndUser_Username(profile.getTribuId(), username)) {
            return false;
        }
        throw new AccessDeniedException("Accès à ce profil adhérent refusé");
    }

    public boolean belongsToHousehold(Long adherentId, String username) {
        return adherentRepository.existsByIdAndUser_Username(adherentId, username)
                || adherentRepository.existsByIdAndTribu_Adherents_User_Username(adherentId, username);
    }

    public AdherentLite update(AdherentLite frontAdherent, boolean profileOnly) {
        Optional<Adherent> indbAdherent = adherentRepository.findById(frontAdherent.getId());
        if (indbAdherent.isPresent()) {
            Adherent dataAdherent = indbAdherent.get();
            updateEmail(frontAdherent, dataAdherent);
            dataAdherent.setNom(frontAdherent.getNom().toUpperCase());
            dataAdherent.setPrenom(frontAdherent.getPrenom().substring(0, 1).toUpperCase() + frontAdherent.getPrenom()
                    .substring(1));

            dataAdherent.setGenre(frontAdherent.getGenre());
            dataAdherent.setNaissance(frontAdherent.getNaissance());
            dataAdherent.setLieuNaissance(frontAdherent.getLieuNaissance());

            if (!Boolean.TRUE.equals(frontAdherent.getTelephoneRepresentant())) {
                dataAdherent.setTelephone(frontAdherent.getTelephone());
            }
            if (!Boolean.TRUE.equals(frontAdherent.getAdresseRepresentant())) {
                dataAdherent.setAdresse(frontAdherent.getAdresse());
                dataAdherent.setCodePostal(frontAdherent.getCodePostal());
                dataAdherent.setVille(frontAdherent.getVille());
            }

            dataAdherent.setMineur(frontAdherent.getMineur());
            if (frontAdherent.getRepresentant() != null) {
                dataAdherent.setRepresentant(getById(frontAdherent.getRepresentant().getId()));
            }

            dataAdherent.setTelephoneRepresentant(frontAdherent.getTelephoneRepresentant());
            dataAdherent.setEmailRepresentant(frontAdherent.getEmailRepresentant());
            dataAdherent.setAdresseRepresentant(frontAdherent.getAdresseRepresentant());
            updateAccords(frontAdherent, dataAdherent);


            isComplet(dataAdherent);
            return reduceAdherent(adherentRepository.save(dataAdherent), profileOnly);
        }

        return null;
    }

    private void updateEmail(AdherentLite frontAdherent, Adherent dataAdherent) {
        if (Boolean.TRUE.equals(frontAdherent.getEmailRepresentant())
                || frontAdherent.getUser() == null || frontAdherent.getUser().getUsername() == null
                || dataAdherent.getUser() == null) {
            return;
        }
        String email = frontAdherent.getUser().getUsername().trim().toLowerCase(Locale.ROOT);
        if (email.equalsIgnoreCase(dataAdherent.getUser().getUsername())) {
            return;
        }
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        boolean canChangeEmail = authentication != null && authentication.isAuthenticated()
                && authentication.getAuthorities().stream().anyMatch(authority ->
                    "ROLE_ADMIN".equals(authority.getAuthority()));
        if (!canChangeEmail) {
            throw new AccessDeniedException("Seul un administrateur peut modifier l'adresse e-mail");
        }
        dataAdherent.getUser().setUsername(email);
    }

    /** Restores missing standard accords and copies the member's consent choices. */
    void updateAccords(AdherentLite frontAdherent, Adherent dataAdherent) {
        if (frontAdherent.getAccords() == null) {
            return;
        }

        Map<Long, Accord> accordsEnBase = dataAdherent.getAccords().stream()
                .filter(accord -> accord.getId() != null)
                .collect(Collectors.toMap(Accord::getId, accord -> accord));

        frontAdherent.getAccords().stream()
                .filter(accord -> accord.getEtat() != null)
                .forEach(accordFront -> {
                    Accord accordEnBase = accordsEnBase.get(accordFront.getId());
                    if (accordFront.getId() == null && (RGPD.equals(accordFront.getNom())
                            || DROIT_IMAGE.equals(accordFront.getNom()))) {
                        accordEnBase = dataAdherent.getAccords().stream()
                                .filter(accord -> accordFront.getNom().equals(accord.getNom()))
                                .findFirst().orElse(null);
                        if (accordEnBase == null) {
                            accordEnBase = accordServices.createAccord(accordFront.getNom(), dataAdherent, null);
                            dataAdherent.getAccords().add(accordEnBase);
                        } else if (accordEnBase.getDatePassage() != null) {
                            return;
                        }
                    }
                    if (accordEnBase == null) {
                        return;
                    }
                    accordEnBase.setEtat(accordFront.getEtat());
                    if (accordEnBase.getDatePassage() == null) {
                        accordEnBase.setDatePassage(
                                accordFront.getDatePassage() == null ? LocalDate.now() : accordFront.getDatePassage());
                    }
                });
    }

    public void deleteAdherent(Long adherentId) {
        Adherent adherent = adherentRepository.findById(adherentId).get();


        adherent.getDerniereVisites().clear();

        adherent.getDerniereModifs().clear();

        adherent.getAdhesions().clear();

        if (adherent.getUser() != null) {
            userServices.deleteuser(adherent.getUser());
        }

        adherentRepository.deleteById(adherentId);


    }

    public Adherent saveNewAdherent(AdherentLite newAdherentFront) {
        Adherent newAdherent = new Adherent();
        newAdherent.setMineur(newAdherentFront.getMineur());
        newAdherent.setGenre(newAdherentFront.getGenre());
        newAdherent.setVille(newAdherentFront.getVille());
        newAdherent.setCodePostal(newAdherentFront.getCodePostal());
        newAdherent.setAdresse(newAdherentFront.getAdresse());
        newAdherent.setTelephone(newAdherentFront.getTelephone());
        newAdherent.setAdresseRepresentant(newAdherentFront.getAdresseRepresentant());
        newAdherent.setEmailRepresentant(newAdherentFront.getEmailRepresentant());
        newAdherent.setTelephoneRepresentant(newAdherentFront.getTelephoneRepresentant());

        newAdherent.setLieuNaissance(newAdherentFront.getLieuNaissance());
        newAdherent.setNaissance(newAdherentFront.getNaissance());
        newAdherent.setNom(newAdherentFront.getNom());
        newAdherent.setPrenom(newAdherentFront.getPrenom());
        if (newAdherentFront.getRepresentant() != null) {
            newAdherent.setRepresentant(getById(newAdherentFront.getRepresentant().getId()));
        }

        if (newAdherentFront.getTribuId() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tribu obligatoire");
        }
        Tribu tribu = tribuServices.getTribuByUuid(newAdherentFront.getTribuId());
        if (tribu == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tribu introuvable");
        }
        newAdherent.setTribu(tribu);

        String username = newAdherentFront.getUser() == null ? null : newAdherentFront.getUser().getUsername();
        if (StringUtils.isBlank(username)) {
            username = "adherent-" + UUID.randomUUID() + "@sans-email.invalid";
        }
        User newUser = userServices.addNewUser(username.trim().toLowerCase(Locale.ROOT), UUID.randomUUID().toString());
        newAdherent.setUser(newUser);
        newAdherentFront.getAccords().stream()
                .filter(accord -> StringUtils.isNotBlank(accord.getNom()))
                .forEach(accord -> {
            Accord nouvelAccord = new Accord(accord.getNom(), accord.getTitle(), accord.getValide(), accord.getRefus(), accord.getRefusable(), accord.getText());
            if (accord.getEtat() != null) {
                nouvelAccord.setEtat(accord.getEtat());
                nouvelAccord.setDatePassage(accord.getDatePassage() == null ? LocalDate.now() : accord.getDatePassage());
            }
            newAdherent.getAccords().add(nouvelAccord);
        });
        isComplet(newAdherent);

        return save(newAdherent);
    }


    public Adherent save(Adherent adherent) {
        return adherentRepository.save(adherent);
    }

    public Adherent newAdherent(UUID tribuId, boolean initialiseRGPD) {
        Tribu tribu;
        if (tribuId == null) {
            tribu = new Tribu(UUID.randomUUID());
        } else {
            tribu = tribuServices.getTribuByUuid(tribuId);
            if (tribu == null) {
                tribu = new Tribu(UUID.randomUUID());
            }
        }
        tribuServices.save(tribu);

        Adherent adherent = new Adherent();
        adherent.setPrenom("");
        adherent.setNom("");
        adherent.setMineur(false);
        adherent.setCompletAdhesion(false);
        adherent.setTribu(tribu);

        save(adherent);
        Accord accordRgpd = accordServices.createAccord(RGPD, adherent, null);
        if (initialiseRGPD) {
            accordRgpd.setEtat(true);
            accordRgpd.setDatePassage(LocalDate.now());
        }
        adherent.getAccords().add(accordRgpd);
        adherent.getAccords().add(accordServices.createAccord(DROIT_IMAGE, adherent, null));

        save(adherent);
        return adherent;
    }


    void isComplet(Adherent adherent) {

        if (StringUtils.isNotBlank(adherent.getNom()) &&
                StringUtils.isNotBlank(adherent.getPrenom()) &&
                adherent.getNaissance() != null &&
                adherent.getLieuNaissance() != null &&
                adherent.getGenre() != null &&
                hasValidatedAccords(adherent) &&
                (adherent.getAdresse() != null || adherent.getRepresentant() != null) &&
                (adherent.getTelephone() != null || adherent.getRepresentant() != null)
        ) {
            adherent.setCompletAdhesion(true);
//            setActiviteNm1(adherent);
        } else {
            adherent.setCompletAdhesion(false);
        }

    }

    public boolean hasValidatedAccords(Adherent adherent) {
        return adherent.getAccords() != null
                && adherent.getAccords().stream().anyMatch(accord -> RGPD.equals(accord.getNom())
                    && Boolean.TRUE.equals(accord.getEtat()) && accord.getDatePassage() != null)
                && adherent.getAccords().stream().anyMatch(accord -> DROIT_IMAGE.equals(accord.getNom())
                    && accord.getEtat() != null && accord.getDatePassage() != null);
    }


    public void setActiviteNm1(Adherent adherent) {
        if (adherent.getMineur()) {
            adherent.getTribu().getAutorisations().stream().filter(activiteNm1 -> activiteNm1.getHoraire().contains("Mineur")).forEach(activiteNm1 -> {
                activiteNm1.setHoraire("Autorisation d'inscription manuelle");
                activiteNm1.setAdherent(adherent);
                adherent.getActivitesNm1().add(activiteNm1);
            });
        } else {
            adherent.getTribu().getAutorisations().stream().filter(activiteNm1 -> activiteNm1.getHoraire().contains("Majeur")).forEach(activiteNm1 -> {
                activiteNm1.setHoraire("Autorisation d'inscription manuelle");
                activiteNm1.setAdherent(adherent);
                adherent.getActivitesNm1().add(activiteNm1);
            });
        }


    }

    public Adherent fillAdherent(AdherentLite frontAdherent, Adherent dataAdherent) {

        return dataAdherent;
    }


    public Set<ActiviteLite> getAllCours(String username) {
        User user = userServices.findByEmail(username);
        Set<ActiviteLite> activiteLites = user.getAdherent().getCours().stream().map(activite -> {
            Set<AdherentLite> adherentsLite = activite.getAdhesions().stream().map(this::veryReduceAdherent).collect(Collectors.toSet());

            adherentsLite.addAll(activite.getSousClassement().stream().map(this::veryReduceAdherent).collect(Collectors.toSet()));

            return ActiviteLite.builder().id(activite.getId())
                    .salle(activite.getNomSalle())
                    .lien(activite.getLien())
                    .horaire(activite.getHoraire())
                    .nom(activite.getNom())
                    .adherents(adherentsLite).build();
        }).collect(Collectors.toSet());
        return activiteLites;
    }

    private AdherentLite veryReduceAdherent(Adhesion adhesion) {
        AdherentLite adhLite = AdherentLite.builder().id(adhesion.getAdherent().getId())
                .prenom(adhesion.getAdherent().getPrenom())
                .nom(adhesion.getAdherent().getNom())
                .accords(adhesion.getAccords())
                .telephone(adhesion.getAdherent().getTelephone())
                .email(Boolean.TRUE.equals(adhesion.getAdherent().getEmailRepresentant()) && adhesion.getAdherent().getRepresentant() != null ? adhesion.getAdherent().getRepresentant().getUser().getUsername() : adhesion.getAdherent().getUser().getUsername())
                .mineur(adhesion.getAdherent().getMineur())
                .naissance((adhesion.getAdherent().getNaissance()))
                .representant(adhesion.getAdherent().getRepresentant() != null ? reduceAdherent(adhesion.getAdherent().getRepresentant()) : null)
                .telephoneRepresentant(adhesion.getAdherent().getTelephoneRepresentant())
                .adresseRepresentant(adhesion.getAdherent().getAdresseRepresentant())
                .emailRepresentant(adhesion.getAdherent().getEmailRepresentant())
                .statut(adhesion.getStatutActuel())
                .commentaire(adhesion.getRemarqueSecretariat())
                .flag(adhesion.getFlag())
                .paiement(adhesion.getValidPaiementSecretariat())
                .build();
        Optional<Accord> accordimage = adhesion.getAdherent().getAccords().stream().filter(accord -> accord.getNom().equals("DroitImage")).findFirst();
        if (accordimage.isPresent()) {
            adhLite.getAccords().add(accordimage.get());
        }
        return adhLite;
    }

    public List<Long> getAllId() {
        return adherentRepository.getAllIds();
    }

    public Adherent getById(Long adherentId) {
        return adherentRepository.findById(adherentId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Adhérent introuvable"));
    }


    public List<Accord> addAccord(Long adherentId, String nomAccord) {
        Adherent indbAdherent = adherentRepository.findById(adherentId).get();
        if (indbAdherent.getAccords().stream().noneMatch(accord -> nomAccord.equals(accord.getNom()))) {
            indbAdherent.getAccords().add(accordServices.createAccord(nomAccord, indbAdherent, null));
        }
        return adherentRepository.save(indbAdherent).getAccords();
    }

    public List<Accord> removeAccord(Long adherentId, String nomAccord) {
        Adherent indbAdherent = adherentRepository.findById(adherentId).get();
        if (indbAdherent.getAccords().stream().anyMatch(accord -> nomAccord.equals(accord.getNom()))) {
            indbAdherent.getAccords().remove(indbAdherent.getAccords().stream().filter(accord -> nomAccord.equals(accord.getNom())).findFirst().get());
        }
        return adherentRepository.save(indbAdherent).getAccords();
    }

    public List<Adherent> getAll() {
        List<Adherent> adherents = adherentRepository.findAll().stream()
                .sorted(Comparator.comparing(Adherent::getNom)
                        .thenComparing((Adherent::getPrenom)))
                .collect(Collectors.toList());
        ;
        return adherents;
    }

    @Autowired
    PdfService pdfService;
    @Value("${image-storage-dir}")
    private Path imageStorageDir;

    public void regenerate(Long adherentId) {
        Adherent indbAdherent = adherentRepository.findById(adherentId).get();
        byte[] attestation = pdfService.generateSynthese(indbAdherent);
        Path prePath = this.imageStorageDir.resolve(String.valueOf(indbAdherent.getId()));
        try {
            if (!Files.exists(prePath)) {
                Files.createDirectories(prePath);
            }
            final Path targetPath = prePath.resolve("Attestation_ALOD_" + indbAdherent.getPrenom() + "_" + indbAdherent.getNom() + ".pdf");
            try (InputStream in = new ByteArrayInputStream(attestation)) {
                try (OutputStream out = Files.newOutputStream(targetPath, StandardOpenOption.CREATE)) {
                    in.transferTo(out);

                }
            }
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    public List<AdherentExport> getAllExportFlat() {
        List<AdherentExport> adherentExports = new ArrayList<>();
        List<Adherent> adherents = adherentRepository.findAll();

        adherents.forEach(adherent -> {
            List<Adhesion> tmpAdhesions = adherent.getAdhesions().stream().toList();
            AdherentExport adherentExport = new AdherentExport();

            adherentExport.setId(adherent.getId());
            adherentExport.setPrenom(adherent.getPrenom());
            adherentExport.setNom(adherent.getNom());
            adherentExport.setGenre(adherent.getGenre());
            adherentExport.setLieuNaissance(adherent.getLieuNaissance());
            adherentExport.setNaissance(adherent.getNaissance());

            adherentExport.setAdresse(Boolean.TRUE.equals(adherent.getAdresseRepresentant()) && adherent.getRepresentant() != null ?
                    adherent.getRepresentant().getAdresse() : adherent.getAdresse());
            adherentExport.setCp(Boolean.TRUE.equals(adherent.getAdresseRepresentant()) && adherent.getRepresentant() != null ?
                    adherent.getRepresentant().getCodePostal() : adherent.getCodePostal());
            adherentExport.setVille(Boolean.TRUE.equals(adherent.getAdresseRepresentant()) && adherent.getRepresentant() != null ?
                    adherent.getRepresentant().getVille() : adherent.getVille());
            adherentExport.setEmail(Boolean.TRUE.equals(adherent.getEmailRepresentant()) && adherent.getRepresentant() != null ? adherent.getRepresentant().getUser().getUsername() : adherent.getUser().getUsername());
            adherentExport.setTelephone(Boolean.TRUE.equals(adherent.getTelephoneRepresentant()) && adherent.getRepresentant() != null ?
                    adherent.getRepresentant().getTelephone() : adherent.getTelephone());

            adherentExport.setMajorite(adherent.getMineur() ? "Mineur" : "Majeur");

            if (!tmpAdhesions.isEmpty()) {
                adherentExport.setActivite1(tmpAdhesions.get(0).getActivite().getNom());
                adherentExport.setStatutAdhesion1(tmpAdhesions.get(0).getStatutActuel());

                if (tmpAdhesions.size() > 1) {
                    adherentExport.setActivite2(tmpAdhesions.get(1).getActivite().getNom());
                    adherentExport.setStatutAdhesion2(tmpAdhesions.get(1).getStatutActuel());
                }
                if (tmpAdhesions.size() > 2) {
                    adherentExport.setActivite3(tmpAdhesions.get(2).getActivite().getNom());
                    adherentExport.setStatutAdhesion3(tmpAdhesions.get(2).getStatutActuel());
                }
                if (tmpAdhesions.size() > 3) {
                    adherentExport.setActivite4(tmpAdhesions.get(3).getActivite().getNom());
                    adherentExport.setStatutAdhesion4(tmpAdhesions.get(3).getStatutActuel());
                }
                if (tmpAdhesions.size() > 4) {
                    adherentExport.setActivite5(tmpAdhesions.get(4).getActivite().getNom());
                    adherentExport.setStatutAdhesion5(tmpAdhesions.get(4).getStatutActuel());
                }
            }
            adherentExport.setActivitesNm1(adherent.getActivitesNm1().stream()
                    .map(activite -> activite.getNom() + " " + activite.getHoraire())
                    .collect(Collectors.joining(", ")));
            adherentExports.add(adherentExport);
        });

        return adherentExports.stream()
                .sorted(Comparator.comparing(AdherentExport::getNom, Comparator.nullsLast(String::compareTo))
                        .thenComparing(AdherentExport::getPrenom, Comparator.nullsLast(String::compareTo)))
                .collect(Collectors.toList());

    }

    public List<AdherentFlat> getAllFlat() {
        return adherentRepository.findAll().stream()
                .map(this::toAdherentFlat)
                .sorted(Comparator.comparing(AdherentFlat::getNomPrenom))
                .collect(Collectors.toList());
    }

    public Page<AdherentFlat> getPage(String search, String activite, String activiteNm1,
                                     Pageable pageable, Set<Long> sectionIds) {
        Specification<Adherent> specification = (root, query, criteriaBuilder) -> {
            List<Predicate> predicates = new ArrayList<>();
            String activityPattern = StringUtils.isBlank(activite) ? null : "%" + activite.trim().toLowerCase() + "%";
            if (!sectionIds.isEmpty() || activityPattern != null) {
                predicates.add(SectionListingSpecifications.adherents(sectionIds, activityPattern)
                        .toPredicate(root, query, criteriaBuilder));
            }
            if (search != null && !search.isBlank()) {
                String pattern = "%" + search.trim().toLowerCase() + "%";
                Join<Adherent, User> user = root.join("user", JoinType.LEFT);
                predicates.add(criteriaBuilder.or(
                        criteriaBuilder.like(criteriaBuilder.lower(root.get("nom")), pattern),
                        criteriaBuilder.like(criteriaBuilder.lower(root.get("prenom")), pattern),
                        criteriaBuilder.like(criteriaBuilder.lower(root.get("telephone")), pattern),
                        criteriaBuilder.like(criteriaBuilder.lower(root.get("adresse")), pattern),
                        criteriaBuilder.like(criteriaBuilder.lower(root.get("ville")), pattern),
                        criteriaBuilder.like(criteriaBuilder.lower(user.get("username")), pattern)
                ));
            }
            if (activiteNm1 != null && !activiteNm1.isBlank()) {
                String pattern = "%" + activiteNm1.trim().toLowerCase() + "%";
                Join<Adherent, ActiviteNm1> activitesNm1 = root.join("activitesNm1", JoinType.LEFT);
                predicates.add(criteriaBuilder.or(
                        criteriaBuilder.like(criteriaBuilder.lower(activitesNm1.get("nom")), pattern),
                        criteriaBuilder.like(criteriaBuilder.lower(activitesNm1.get("horaire")), pattern)
                ));
            }
            query.distinct(true);
            return criteriaBuilder.and(predicates.toArray(new Predicate[0]));
        };
        Pageable sortedPageable = PageRequest.of(
                pageable.getPageNumber(),
                pageable.getPageSize(),
                Sort.by(
                        Sort.Order.asc("nom"),
                        Sort.Order.asc("prenom")
                )
        );
        return adherentRepository.findAll(specification, sortedPageable).map(this::toAdherentFlat);
    }

    private AdherentFlat toAdherentFlat(Adherent adherent) {
        AdherentFlat adherentFlat = new AdherentFlat();

        StringBuilder adhesions = new StringBuilder();
        adherent.getAdhesions().stream()
                .map(Adhesion::getActivite)
                .forEach(activite -> adhesions.append(activite.getNom()).append(" ").append(activite.getHoraire()).append("\n\r"));
        adherentFlat.setAdhesions(adhesions.toString());

        StringBuilder activitesNm1 = new StringBuilder();
        adherent.getActivitesNm1().forEach(activite -> activitesNm1.append(activite.getNom())
                .append(" ").append(activite.getHoraire()).append("\n\r"));
        adherentFlat.setActivitesNm1(activitesNm1.toString());

        StringBuilder accords = new StringBuilder();
        adherent.getAccords().forEach(accord -> accords.append(accord.getNom())
                .append(" ").append(accord.getEtat()).append("\n\r"));
        adherentFlat.setAccords(accords.toString());

        adherentFlat.setId(adherent.getId());
        adherentFlat.setEmail(Boolean.TRUE.equals(adherent.getEmailRepresentant()) && adherent.getRepresentant() != null
                && adherent.getRepresentant().getUser() != null
                ? adherent.getRepresentant().getUser().getUsername()
                : adherent.getUser() != null ? adherent.getUser().getUsername() : null);
        adherentFlat.setTelephone(Boolean.TRUE.equals(adherent.getTelephoneRepresentant()) && adherent.getRepresentant() != null
                ? adherent.getRepresentant().getTelephone() : adherent.getTelephone());
        adherentFlat.setAdresse(Boolean.TRUE.equals(adherent.getAdresseRepresentant()) && adherent.getRepresentant() != null
                ? adherent.getRepresentant().getAdresse() + " " + adherent.getRepresentant().getCodePostal() + " " + adherent.getRepresentant().getVille()
                : adherent.getAdresse() + " " + adherent.getCodePostal() + " " + adherent.getVille());
        adherentFlat.setNaissance(adherent.getNaissance());
        adherentFlat.setPrenom(adherent.getPrenom());
        adherentFlat.setNom(adherent.getNom());
        adherentFlat.setNomPrenom((Objects.equals(adherent.getNom(), "") ? "zzzz" : adherent.getNom())
                + (Objects.equals(adherent.getPrenom(), "") ? "zzzz" : adherent.getPrenom()));
        adherentFlat.setLieuNaissance(adherent.getLieuNaissance());
        adherentFlat.setTribuId(adherent.getTribu() == null ? null : adherent.getTribu().getUuid());
        adherentFlat.setRoles(adherent.getUser() != null && adherent.getUser().getRoles() != null
                ? adherent.getUser().getRoles().stream().toList() : List.of());
        adherentFlat.setReferentActivite(!adherent.getActivitesReferent().isEmpty());
        adherentFlat.setReferentSection(adherent.getUser() != null && adherent.getUser().getId() != null
                && sectionRepository.existsByReferents_Id(adherent.getUser().getId()));
        return adherentFlat;
    }

    public List<AdherentLite> getByRole(ERole role) {
        return adherentRepository.findByUserRole(role).stream().map(this::reduceAdherent).collect(Collectors.toList());
    }

    public List<AdherentLite> getLites(Collection<Adherent> adherents) {
        return adherents.stream().map(this::reduceAdherent).toList();
    }

    private AdherentLite reduceAdherent(Adherent adherent) {
        return reduceAdherent(adherent, false);
    }

    private AdherentLite reduceAdherent(Adherent adherent, boolean profileOnly) {
        Tribu tribu = adherent.getTribu();

        StringBuilder activites = new StringBuilder();
        if (!profileOnly) {
            adherent.getAdhesions().forEach(adhesion -> activites.append(adhesion.getActivite().getNom())
                    .append(" ").append(adhesion.getActivite().getHoraire()).append("\n\r"));
        }

        AdherentLite adherentLite = AdherentLite.builder()
                .id(adherent.getId())
                .prenom(adherent.getPrenom())
                .adhesions(profileOnly ? Set.of() : adhesionServices.reduceAdhesions(adherent.getAdhesions()))
                .nom(adherent.getNom())
                .genre(adherent.getGenre())
                .completAdhesion(adherent.getCompletAdhesion())
                .nomPrenom((Objects.equals(adherent.getNom(), "") ? "zzzz" : adherent.getNom()) + (Objects.equals(adherent.getPrenom(), "") ? "zzzz" : adherent.getPrenom()))
                .adresse(adherent.getAdresse())
                .codePostal(adherent.getCodePostal())
                .ville(adherent.getVille())
                .email(Boolean.TRUE.equals(adherent.getEmailRepresentant()) && adherent.getRepresentant() != null
                        && adherent.getRepresentant().getUser() != null
                        ? adherent.getRepresentant().getUser().getUsername()
                        : adherent.getUser() != null ? adherent.getUser().getUsername() : null)
                .telephone(adherent.getTelephone())
                .mineur(adherent.getMineur())
                .representant(adherent.getRepresentant() != null ? ReduceRepresentant(adherent.getRepresentant()) : null)
                .telephoneRepresentant(adherent.getTelephoneRepresentant())
                .adresseRepresentant(adherent.getAdresseRepresentant())
                .emailRepresentant(adherent.getEmailRepresentant())
                .lieuNaissance(adherent.getLieuNaissance())
                .naissance(adherent.getNaissance())
                .tribuId(tribu == null ? null : tribu.getUuid())
                .tribuSize(tribu == null ? 0 : tribu.getAdherents().size())
                .accords(adherent.getAccords())
                .activitesNm1(profileOnly ? List.of() : adherent.getActivitesNm1())
                .activites(activites.toString())
                .lien(frontendBaseUrl.replaceAll("/+$", "") + (tribu == null
                        ? "/profil/fiche/" + adherent.getId()
                        : "/profil/" + tribu.getUuid() + "?adherentId=" + adherent.getId()))
                .build();
        if (adherent.getUser() != null) {


            UserLite userLite = new UserLite();
            userLite.setUsername(adherent.getUser().getUsername());
            adherentLite.setUser(userLite);
        }
        return adherentLite;
    }

    private AdherentLite ReduceRepresentant(Adherent adherent) {
        User user = adherent.getUser();
        AdherentLite adherentLite = AdherentLite.builder()
                .id(adherent.getId())
                .prenom(adherent.getPrenom())
                .nom(adherent.getNom())
                .genre(adherent.getGenre())
                .completAdhesion(adherent.getCompletAdhesion())
                .nomPrenom((Objects.equals(adherent.getNom(), "") ? "zzzz" : adherent.getNom()) + (Objects.equals(adherent.getPrenom(), "") ? "zzzz" : adherent.getPrenom()))
                .adresse(adherent.getAdresse())
                .codePostal(adherent.getCodePostal())
                .ville(adherent.getVille())
                .email(user == null ? null : user.getUsername())
                .telephone(adherent.getTelephone())
                .mineur(adherent.getMineur())
                .telephoneRepresentant(adherent.getTelephoneRepresentant())
                .adresseRepresentant(adherent.getAdresseRepresentant())
                .emailRepresentant(adherent.getEmailRepresentant())
                .build();
        if (user != null) {
            UserLite userLite = new UserLite();
            userLite.setUsername(user.getUsername());
            adherentLite.setUser(userLite);
        }
        return adherentLite;
    }

    public Adherent addModification(String userEmail, Long adherentId, String raison) {
        User user = userServices.findByEmail(userEmail);
        Adherent adherent = getById(adherentId);

        Notification nouvelleModif = new Notification();
        nouvelleModif.setDate(LocalDateTime.now());
        nouvelleModif.setUser(user);
        nouvelleModif.setAdherentModif(adherent);
        nouvelleModif.setRaison(raison);
        adherent.getDerniereModifs().add(nouvelleModif);

        adherentRepository.save(adherent);

        return addVisite(userEmail, adherentId);
    }

    public Adherent addVisite(String userEmail, Long adherentId) {
        User user = userServices.findByEmail(userEmail);
        Adherent adherent = getById(adherentId);
        List<Notification> visites = new ArrayList<>(adherent.getDerniereVisites().stream().filter(visite -> visite.getUser().equals(user)).toList());

        if (visites.isEmpty()) {
            Notification nouvelleVisite = new Notification();
            nouvelleVisite.setDate(LocalDateTime.now());
            nouvelleVisite.setUser(user);
            nouvelleVisite.setAdherentVisite(adherent);
            adherent.getDerniereVisites().add(nouvelleVisite);
        } else {
            visites.forEach(notification -> notification.setDate(LocalDateTime.now()));
        }

        return adherentRepository.save(adherent);

    }

    private boolean hasSimpleAdherent(Adherent adherent) {
        return adherent.getRepresentant() != null
                && !hasAdministrativeRole(adherent)
                && adherent.getAdhesions().stream().noneMatch(Adhesion::isValide);
    }

    private boolean hasAloneAdherent(Adherent adherent, Set<Long> idsRepresentants) {
        return !hasAdministrativeRole(adherent)
                && !idsRepresentants.contains(adherent.getId())
                && adherent.getAdhesions().stream().noneMatch(Adhesion::isValide);
    }

    private boolean hasAdministrativeRole(Adherent adherent) {
        if (adherent.getUser() != null) {
            return (adherent.getUser().getId() != null && sectionRepository.existsByReferents_Id(adherent.getUser().getId()))
                    || adherent.getUser().getRoles().stream().anyMatch(role ->
                    role == ROLE_ADMIN
                            || role == ROLE_BUREAU
                            || role == ROLE_MEMBRECA
                            || role == ROLE_COMPTABLE
                            || role == ROLE_ENCADRANT
            );
        }
        return false;
    }

    //Pour la nouvelle année
    @Transactional
    public void nouvelleAnnee() {
        List<Adherent> adherents = adherentRepository.findAll();

        log.info("Récupération des adhérents {}", adherents.size());
        //on supprime les adhérents avec représentant qui n'avaient pas d'activité ni d'activité NM1
        adherentRepository.deleteAll(adherents.stream()
                .filter(this::hasSimpleAdherent)
                .toList());

        adherentRepository.flush();
        List<Adherent> adherents2 = adherentRepository.findAll();
        log.info("Récupération des adhérents après premier nettoyage {}", adherents2.size());
        Set<Long> idsRepresentants = adherents2.stream()
                .map(Adherent::getRepresentant)
                .filter(Objects::nonNull)
                .map(Adherent::getId)
                .collect(Collectors.toSet());

        //on supprime les adhérents qui ne sont pas des représentants qui n'avaient pas d'activité ni d'activité NM1
        adherentRepository.deleteAll(adherents2.stream()
                .filter(adherent -> hasAloneAdherent(adherent, idsRepresentants))
                .toList());

        adherentRepository.flush();

        List<Adherent> adherents3 = adherentRepository.findAll();
        log.info("Récupération des adhérents après second nettoyage {}", adherents3.size());
        // on transforme les adhésions en adhésions NM1
        adherents3.stream().forEach(adherent -> {
            List<ActiviteNm1> activitesNm1 = adherent.getActivitesNm1();
            activitesNm1.clear();
            activitesNm1.addAll(adherent.getAdhesions().stream().filter(Adhesion::isValide).map(this::convertAdh).toList());

            adhesionRepository.deleteAll(adherent.getAdhesions());
            adherent.getAdhesions().removeAll(adherent.getAdhesions());
            adherentRepository.save(adherent);
        });
        log.info("Fin de la mise a jour des adhésions");
    }

    public ActiviteNm1 convertAdh(Adhesion adhesion) {
        ActiviteNm1 activiteNm1 = new ActiviteNm1();
        activiteNm1.setActiviteId(adhesion.getActivite().getId());
        activiteNm1.setAdherent(adhesion.getAdherent());
        activiteNm1.setNom(adhesion.getActivite().getNom());
        activiteNm1.setHoraire(adhesion.getActivite().getHoraire());
        activiteNm1.setGroupe(adhesion.getActivite().getGroupe());
        activiteNm1.setSalle(adhesion.getActivite().getNomSalle());
        activiteNm1.setTarif(adhesion.getActivite().getTarif());
        activiteNm1.setGroupeFiltre(adhesion.getActivite().getGroupeFiltre());
        return activiteNm1;
    }

    public void cleanNotification() {

        List<Adherent> adherents = adherentRepository.findAll();
        adherents.stream().forEach(adherent -> {
            adherent.setDerniereModifs(null);
            adherent.setDerniereVisites(null);
        });
        adherentRepository.saveAllAndFlush(adherents);
        List<Notification> notifications = notificationRepository.findAll();
        notifications.forEach(notification -> {
            notification.setUser(null);
        });
        notificationRepository.deleteAll();
    }

    public void refreshAccords() {
        accordServices.refreshAccords();

    }
}
