import { COMPETITION_ADHESION_STATUSES, GENERAL_ADHESION_STATUSES } from '../../models/adhesion-statuses';
import { Observable } from 'rxjs';
import { Component, DestroyRef, OnInit, inject, Input } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { AdherentNewsletterSubscription, MailService } from '../../_services/mail.service';
import { registerApiViewRefresh } from 'src/app/_services/api-render.service';
import { Accord, Activite, ActiviteDropDown, Adherent, Adhesion, Document, ERole, Tribu, User } from '../../models';

import { ActiviteCatalogue, ActiviteService } from '../../_services/activite.service';
import { AdherentService, AdherentUpdate } from 'src/app/_services/adherent.service';
import { faRefresh, faCirclePause, faClock, faEye, faCircleQuestion, faCircleXmark, faCloudDownloadAlt, faPencilSquare, faSquarePlus, faSquareMinus, faCircleCheck } from '@fortawesome/free-solid-svg-icons';
import { AdhesionService } from 'src/app/_services/adhesion.service';
import {  Router } from '@angular/router';
import { ParamService } from 'src/app/_services/param.service';
import { ToastService } from '../../_services/toast.service';
import { UtilService } from 'src/app/_services/util.service';
import { NgbActiveModal, NgbModal } from '@ng-bootstrap/ng-bootstrap';
import { FileService } from 'src/app/_services/file.service';
import { TokenStorageService } from 'src/app/_services/token-storage.service';
import { UserService } from 'src/app/_services/user.service';
import { FaIconComponent } from '@fortawesome/angular-fontawesome';
import { NgClass, NgTemplateOutlet, DatePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { NgbDropdown, NgbDropdownToggle, NgbDropdownMenu, NgbDropdownItem } from '@ng-bootstrap/ng-bootstrap/dropdown';
import { OrderByPipe } from '../../_helpers/sort.pipe';
import { SimpleFilterPipe } from '../../_helpers/simpleFilter.pipe';


@Component({
    selector: 'app-user',
    templateUrl: './user.component.html',
    styleUrls: ['./user.component.css'],
    imports: [FaIconComponent, NgClass, NgTemplateOutlet, FormsModule, NgbDropdown, NgbDropdownToggle, NgbDropdownMenu, NgbDropdownItem, DatePipe, OrderByPipe, SimpleFilterPipe]
})
export class UserComponent implements OnInit {
  readonly rolesDisponibles = [
    { code: ERole.ROLE_ADMIN, libelle: 'Administrateur du site' },
    { code: ERole.ROLE_BUREAU, libelle: 'Bureau' },
    { code: ERole.ROLE_MEMBRECA, libelle: 'Membre du CA' },
    { code: ERole.ROLE_COMPTABLE, libelle: 'Comptable' },
    { code: ERole.ROLE_ENCADRANT, libelle: 'Encadrant' },
    { code: ERole.ROLE_COMMUNICATION_GLOBAL, libelle: 'Communication globale' },
    { code: ERole.ROLE_RESPONSABLE_BOUTIQUE, libelle: 'Responsable boutique' },
    { code: ERole.ROLE_LOGISTIQUE, libelle: 'Logistique' }
  ];
  private readonly apiViewRefresh = registerApiViewRefresh();
  private toastr = inject(ToastService);
  private adherentService = inject(AdherentService);
  private userService = inject(UserService);
  private mailService = inject(MailService);
  private destroyRef = inject(DestroyRef);
  newsletter?: AdherentNewsletterSubscription;
  newsletterBusy = false;
  newsletterError = '';
  newsletterMessage = '';
  newsletterNeedsRefresh = false;
  private newsletterRequest = 0;
  private adhesionService = inject(AdhesionService);
  activiteService = inject(ActiviteService);
  utilService = inject(UtilService);
  private tokenStorageService = inject(TokenStorageService);
  router = inject(Router);
  paramService = inject(ParamService);
  fileService = inject(FileService);



  @Input()
  adherent!: Adherent;
  @Input()
  isRepresentant!: boolean;
  @Input()
  tribu!: Tribu;

  @Input()
  pageMode = false;

  @Input()
  profilTiers = false;

  @Input()
  sectionIds: number[] = [];

  readonly adhesionsEnCoursDeModification = new Set<number>();

  activeModal = inject(NgbActiveModal, { optional: true });
  faRefresh = faRefresh;
  faClock = faClock;
  faCirclePause = faCirclePause;
  faEye = faEye
  faCircleQuestion = faCircleQuestion;
  faCircleXmark = faCircleXmark;
  faCloudDownloadAlt = faCloudDownloadAlt;
  faCircleCheck = faCircleCheck;
  faSquareMinus = faSquareMinus;
  faPencilSquare = faPencilSquare;
  faSquarePlus = faSquarePlus;
  date: { year: number; month: number } | undefined;
  content?: string;
  edit?: boolean
  adultes: Adherent[] = []
  activitesListe: ActiviteDropDown[] = [];
  adhesions: Adhesion[] = [];
  isFailed = false;
  mobile: boolean = false;
  isOpen: boolean = false;
  isInscriptionOpen: boolean = false;
  roleEnCours: string | null = null;
  accordsLoading = false;
  accordsError = false;
  private readonly accordsObligatoires = ['RGPD', 'DroitImage'];

  activites: ActiviteCatalogue[] = []

  showSuccess(message: string) {
    this.toastr.success(message, 'Information');
  }
  showSecretariat() {
    this.toastr.warning("Le secrétariat validera votre dossier lorsqu'il sera complet", "Secrétariat");
  }
  showWarning(message: string) {
    this.toastr.warning(message, 'Attention');
  }
  showError(message: string) {
    this.toastr.error("Une erreur est survenue, recharger la page et recommencez. si le problème persiste contactez l'administrateur<br />" + message, 'Erreur');
  }

  windows_width: number = 0;
  ngOnInit(): void {
    // Les membres sans compte peuvent être consultés et recevoir une adresse e-mail.
    this.adherent.user ??= new User();
    if (!this.profilTiers) this.initialiserAccords();

    this.paramService.getAllBoolean().subscribe({
      next: (data) => {
        this.isInscriptionOpen = data.filter(param => param.paramName == "Inscription")[0].paramValue;
        this.isOpen = data.filter(param => param.paramName == "Ouvert")[0].paramValue;
      },
      error: (error) => {
        this.isInscriptionOpen = false;
        this.isOpen = false;
      }
    });


    this.adultes = this.tribu.adherents.filter(adh => adh.mineur == false && adh.representant == null && adh.id != this.adherent.id);

    if (this.isRepresentant) {
      this.adherent.mineur = false;
    }

    console.log(window.innerWidth)
    this.windows_width = window.innerWidth;
    if (window.innerWidth <= 1080) { // 768px portrait
      this.mobile = true;
    }

    if (!this.profilTiers) {
      this.activiteService.fillObjects(this.activites, this.activitesListe, this.adherent);
    }
    this.fillFiles();
    this.chargerNewsletter();
  }

  initialiserAccords(): void {
    this.adherent.accords ??= [];
    if (!this.accordsAdherentEnregistres(this.adherent)) {
      this.adherent.completAdhesion = false;
      this.adherent.edit = true;
    }
    const manquants = this.accordsObligatoires.filter(nom =>
      !this.adherent.accords.some(accord => accord.nom === nom));
    if (manquants.length === 0 || this.accordsLoading) return;

    this.accordsLoading = true;
    this.accordsError = false;
    this.paramService.getAllText().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: textes => {
        this.accordsLoading = false;
        if (manquants.some(nom => !textes.some(texte => texte.paramName === nom && texte.paramValue))) {
          this.accordsError = true;
          return;
        }
        for (const nom of manquants) {
          if (this.adherent.accords.some(accord => accord.nom === nom)) continue;
          const image = nom === 'DroitImage';
          this.adherent.accords = [...this.adherent.accords, Object.assign(new Accord(), {
            nom,
            title: image ? "Droit à l'image" : "Autorisation d'utilisation des données personnelles",
            text: textes.find(texte => texte.paramName === nom)!.paramValue,
            etat: true,
            refusable: image,
            valide: image ? "J'accepte l'utilisation de mon image" : "J'accepte l'utilisation de mes données personnelles",
            refus: image ? "Je refuse l'utilisation de mon image" : undefined,
            datePassage: null
          })];
        }
      },
      error: () => {
        this.accordsLoading = false;
        this.accordsError = true;
      }
    });
  }

  accordsAdherentRenseignes(adherent: Adherent): boolean {
    return !this.accordsLoading && !this.accordsError && this.accordsObligatoires.every(nom =>
      adherent.accords?.some(accord => accord.nom === nom && accord.etat != null
        && (nom !== 'RGPD' || accord.etat === true)));
  }

  accordsAdherentEnregistres(adherent: Adherent): boolean {
    return this.accordsAdherentRenseignes(adherent) && this.accordsObligatoires.every(nom =>
      adherent.accords.some(accord => accord.nom === nom && accord.datePassage != null));
  }

  get newsletterAvecEmailRepresentant(): boolean {
    return !!this.adherent?.representant && this.adherent.emailRepresentant === true;
  }

  chargerNewsletter(): void {
    const request = ++this.newsletterRequest;
    if (!this.hasPersistedAdherent() || this.newsletterAvecEmailRepresentant) {
      this.newsletter = undefined;
      this.newsletterBusy = false;
      this.newsletterNeedsRefresh = false;
      this.newsletterError = '';
      this.newsletterMessage = '';
      return;
    }
    this.newsletterBusy = true;
    this.newsletterError = '';
    this.newsletterMessage = '';
    this.mailService.getAdherentNewsletter(this.adherent.id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: subscription => {
        if (request !== this.newsletterRequest) return;
        this.newsletter = subscription;
        this.newsletterBusy = false;
        this.newsletterNeedsRefresh = false;
      },
      error: error => {
        if (request !== this.newsletterRequest) return;
        this.newsletterBusy = false;
        this.newsletterNeedsRefresh = true;
        this.newsletterError = error.error?.detail || 'Le statut newsletter est indisponible. Actualisez pour réessayer.';
      }
    });
  }

  modifierNewsletter(subscribed: boolean): void {
    const subscription = this.newsletter;
    if (!this.hasPersistedAdherent() || this.newsletterAvecEmailRepresentant || this.newsletterBusy || this.newsletterNeedsRefresh || !subscription?.canModify
      || subscribed && !subscription.canSubscribe) return;
    if (subscribed && subscription.status === 'BLOCKED' && !window.confirm(
      `Réabonner l’adresse ${subscription.email} à la newsletter ? Le déblocage e-mail dans Brevo s’applique aussi aux autres listes auxquelles cette adresse appartient.`)) return;
    const request = ++this.newsletterRequest;
    this.newsletterBusy = true;
    this.newsletterError = '';
    this.newsletterMessage = '';
    this.mailService.updateAdherentNewsletter(this.adherent.id, subscribed, subscription.email)
      .pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
        next: result => {
          if (request !== this.newsletterRequest) return;
          this.newsletter = result;
          this.newsletterBusy = false;
          this.newsletterMessage = subscribed
            ? result.status === 'SUBSCRIBED' ? 'Votre abonnement à la newsletter est enregistré.'
              : 'Brevo conserve un désabonnement pour cette liste. Contactez le secrétariat pour finaliser le réabonnement.'
            : 'Vous n’êtes plus abonné à la liste Newsletter ALOD.';
        },
        error: error => {
          if (request !== this.newsletterRequest) return;
          this.newsletterBusy = false;
          this.newsletterNeedsRefresh = true;
          this.newsletterError = error.error?.detail || 'La modification n’a pas pu être confirmée. Actualisez le statut avant de réessayer.';
        }
      });
  }

  // Les droits appartiennent au compte connecté, indépendamment du profil consulté.
  get showAdmin(): boolean {
    return this.tokenStorageService.getUser().roles?.includes('ROLE_ADMIN') ?? false;
  }

  get canChangeEmail(): boolean {
    return this.showAdmin;
  }

  get canManageRoles(): boolean {
    return this.showAdmin;
  }

  hasRole(role: ERole): boolean {
    return this.adherent.user?.roles?.includes(role) ?? false;
  }

  canChangeRole(role: ERole): boolean {
    if (role === ERole.ROLE_ADMIN) return this.showAdmin;
    return this.canManageRoles;
  }

  modifierRole(role: ERole, event: Event): void {
    const checkbox = event.target as HTMLInputElement;
    const previousValue = this.hasRole(role);
    if (!this.canChangeRole(role) || this.roleEnCours || !this.adherent.user?.username) {
      checkbox.checked = previousValue;
      return;
    }

    this.roleEnCours = role;
    const request = checkbox.checked
      ? this.userService.grantUser(role, this.adherent.user.username)
      : this.userService.unGrantUser(role, this.adherent.user.username);
    request.subscribe({
      next: user => {
        this.adherent.user.roles = user.roles;
        this.roleEnCours = null;
        this.showSuccess('Les rôles de l’adhérent ont été mis à jour');
      },
      error: error => {
        checkbox.checked = previousValue;
        this.roleEnCours = null;
        this.showError(error.error?.message || error.message);
      }
    });
  }



  chooseAdherent(adherent: Adherent) {
    this.adherent.representant = adherent;
    this.adherent.emailRepresentant = true;
    this.adherent.adresseRepresentant = true;
    this.adherent.telephoneRepresentant = true;
  }

  private modalService = inject(NgbModal);
  newAdherent() {
    this.adherentService.newAdherentDansTribu(this.tribu.uuid).subscribe({
      next: (data) => {
        const modalRef = this.modalService.open(UserComponent, {
          size: 'xl',
          centered: true,
          backdrop: 'static',
          scrollable: true
        });

        modalRef.componentInstance.tribu = this.tribu;
        modalRef.componentInstance.adherent = data;
        modalRef.componentInstance.isRepresentant = true;
        modalRef.result.then((data) => {
          console.log(data)
          this.adherent.representant = data
          // on close
        }, (reason) => {
          console.log(reason)
          // on dismiss
        });
      },
      error: (error) => {
        this.isFailed = true;
        this.showError(error.message)
      }
    });
  }

  changeActivite(adhesion: Adhesion, activiteId: number) {
    this.adhesionService.changeActivite(adhesion.id, activiteId).subscribe({
      next: (data) => {
        this.showSuccess("Changement d'activité réussie pour l'adhérent "+this.adherent.prenom +" "+this.adherent.nom)
        adhesion.activite = data;
      },
      error: (error) => {
        console.log(error)
        this.showError(error.error.message)
      }
    });
  }

  choixActivites(adherent: Adherent) {
    if (!adherent.completAdhesion || !this.accordsAdherentEnregistres(adherent)) return;
    console.log(this.activitesListe)
    this.utilService.openModalChoixActivite(this.activitesListe, this.showAdmin).then((data) => {
      console.log(data)
      // on close
      this.choisir(adherent, data);
    }, (reason) => {
      console.log(reason)
      // on dismiss
    });

  }


  udpadteMineur(adherent: Adherent) {
    let anneeRef = new Date().getFullYear()
    let anneeAdh = new Date(adherent.naissance).getFullYear()

    let age = anneeRef - anneeAdh
    if (age >= 18) {
      adherent.mineur = false
    } else {
      adherent.mineur = true
    }
  }

  onSubmit(adherent: Adherent): void {
    if (!this.peutEnregistrerFiche(adherent)) return;
    if (!this.profilTiers && adherent.mineur && this.tribu.uuid && this.tribu.adherents.length === 1) {
      this.toastr.error("Le premier adhérent doit être majeur", 'Erreur')
    } else if (!this.profilTiers && adherent.mineur && !adherent.representant && this.tribu.uuid) {
      this.toastr.error("L'adhérent mineur doit avoir un représentant majeur", 'Erreur')
    } else {
      adherent.telephone = this.cleaning(adherent.telephone)
      if(adherent.user != null){
        adherent.user.username = this.cleaning(adherent.user.username)
      }

      const miseAJour: AdherentUpdate = {
        id: adherent.id || null,
        prenom: adherent.prenom,
        nom: adherent.nom,
        genre: adherent.genre,
        telephone: adherent.telephone,
        naissance: adherent.naissance,
        lieuNaissance: adherent.lieuNaissance,
        adresse: adherent.adresse,
        codePostal: adherent.codePostal,
        ville: adherent.ville,
        mineur: adherent.mineur,
        adresseRepresentant: adherent.adresseRepresentant,
        telephoneRepresentant: adherent.telephoneRepresentant,
        emailRepresentant: adherent.emailRepresentant,
        tribuId: adherent.tribuId || this.tribu.uuid || null,
        representant: adherent.representant ? { id: adherent.representant.id } : null,
        user: !this.profilTiers && adherent.user?.username?.trim()
          ? { username: adherent.user.username.trim() }
          : null,
        accords: this.profilTiers ? [] : adherent.accords.map(accord => ({
          id: accord.id,
          nom: accord.nom,
          title: accord.title,
          text: accord.text,
          valide: accord.valide,
          refus: accord.refus,
          refusable: accord.refusable,
          etat: accord.etat,
          datePassage: accord.datePassage || null
        }))
      };
      this.adherentService.update(miseAJour).subscribe(
        data => {
          this.showSuccess("L'adhérent à bien été mis à jour")
          if (this.pageMode && adherent.id) {
            // Le retour de la mise à jour contient une fiche réduite. Conserver les détails affichés dans le profil.
            data.adhesions = adherent.adhesions;
            data.activitesNm1 = adherent.activitesNm1;
            data.documents = adherent.documents;
            data.user = Object.assign(new User(), adherent.user, { username: data.user?.username ?? adherent.user?.username });
          }
          data.user ??= new User();
          this.adherent = data;
          this.chargerNewsletter();
          if (!this.profilTiers) {
            this.activites = [];
            this.activitesListe = [];
            this.activiteService.fillObjects(this.activites, this.activitesListe, this.adherent);
          }
          if (this.isRepresentant) {
            this.activeModal?.close(data)
          }
        },
        error => {
          console.log(error)
          this.isFailed = true;
          if (error.status == 409) {
            this.toastr.error("Cette adresse e-mail est déjà utilisée. Veuillez en choisir une autre", 'Erreur')
          } else if (error.status == 403) {
            this.toastr.error(error.error?.detail || error.error?.message || 'Ce profil ne peut pas être modifié.', 'Accès refusé');
          } else {
            this.showError(error.error)
          }



        }
      );
    }
  }


  choisir(adherent: Adherent, activiteId: number) {
    if (!adherent.completAdhesion || !this.accordsAdherentEnregistres(adherent)) return;
    this.adhesionService.add(adherent.id, activiteId).subscribe(
      adhesionBdd => {
        this.showSuccess("L'adhésion à bien été ajoutée, veuillez valider les accords en enregistrant l'adhésion")
        adherent.adhesions.push(adhesionBdd)
        this.activitesListe.find(adh => adh.nom == adhesionBdd.activite?.nom)!.horaires.find(hor => hor.id == activiteId)!.dejaInscrit = true
      },
      error => {
        this.isFailed = true;
        this.showError(error.message)
      }
    );
  }


  isAllAccordsDone(accords: Accord[]): boolean {
    return accords.filter(acc => acc.etat == null).length == 0
  }

  peutEnregistrerFiche(adherent: Adherent): boolean {
    return this.profilTiers || (this.accordsAdherentRenseignes(adherent) && this.isAdherentComplet(adherent));
  }

  isAdherentComplet(adherent: Adherent) {
    const emailRenseigne = !adherent.id || !!adherent.user?.username?.trim();
    if (adherent.representant != null && ((adherent.emailRepresentant || emailRenseigne) &&
      (adherent.telephoneRepresentant || !adherent.telephoneRepresentant && adherent.telephone && adherent.telephone.length > 0) &&
      (adherent.adresseRepresentant || !adherent.adresseRepresentant && adherent.adresse && adherent.adresse.length > 0))
    ) {
      return true;
    }
    else if (emailRenseigne && adherent.telephone && adherent.telephone.length > 0 && adherent.adresse && adherent.adresse.length > 0) {
      return true;
    }
    return false;
  }



  peutGererAdhesion(adhesion: Adhesion): boolean {
    const sectionId = adhesion.activite?.section?.id;
    return this.pageMode && this.sectionIds.length > 0
      && (this.showAdmin || (sectionId != null && this.sectionIds.includes(sectionId)));
  }

  statutsPourAdhesion(adhesion: Adhesion): string[] {
    const statuts = adhesion.activite.section?.type === 'COMPETITION'
      ? COMPETITION_ADHESION_STATUSES : GENERAL_ADHESION_STATUSES;
    const actuel = adhesion.statutActuel?.toString();
    return actuel && !statuts.includes(actuel) ? [actuel, ...statuts] : statuts;
  }

  modifierStatutAdhesion(adhesion: Adhesion, selection: HTMLSelectElement): void {
    const statut = selection.value;
    selection.value = adhesion.statutActuel?.toString() ?? '';
    this.modifierAdhesionGeree(adhesion, () => this.adhesionService.choisirStatut(adhesion.id, statut));
  }

  validerPaiementAdhesion(adhesion: Adhesion): void {
    this.modifierAdhesionGeree(adhesion,
      () => this.adhesionService.updatePaiementSecretariat(adhesion.id, !adhesion.validPaiementSecretariat));
  }

  validerDocumentsAdhesion(adhesion: Adhesion): void {
    this.modifierAdhesionGeree(adhesion,
      () => this.adhesionService.updateDocumentsSecretariat(adhesion.id, !adhesion.validDocumentSecretariat));
  }

  private modifierAdhesionGeree(adhesion: Adhesion, modifier: () => Observable<Adhesion>): void {
    if (!this.peutGererAdhesion(adhesion) || this.adhesionsEnCoursDeModification.has(adhesion.id)) return;
    this.adhesionsEnCoursDeModification.add(adhesion.id);
    modifier().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: updated => {
        adhesion.statutActuel = updated.statutActuel;
        adhesion.dateChangementStatut = updated.dateChangementStatut;
        adhesion.validPaiementSecretariat = updated.validPaiementSecretariat;
        adhesion.validDocumentSecretariat = updated.validDocumentSecretariat;
        adhesion.accords = updated.accords ?? [];
        this.adhesionsEnCoursDeModification.delete(adhesion.id);
      },
      error: error => {
        this.adhesionsEnCoursDeModification.delete(adhesion.id);
        this.showError(error.error?.detail || error.message);
      }
    });
  }

  updateDejaLicencie(adhesion: Adhesion) {

    setTimeout(() => {
      this.adhesionService.updateDejaLicencie(adhesion.id, adhesion.dejaLicencie!).subscribe(
        data => {
          adhesion.statutActuel = data.statutActuel;
          adhesion.accords = data.accords;
        },
        error => {
          this.isFailed = true;
          this.showError(error.message)
        }
      );
    }, 100);
  }

  updateAdhesion(adhesion: Adhesion) {

    this.adhesionService.validation(adhesion.accords, adhesion.id).subscribe(
      data => {
        this.showSuccess("L'adhésion à bien été enregistrée, vous pouvez réaliser le paiement")
        adhesion.statutActuel = data.statutActuel;
        adhesion.accords = data.accords;
      },
      error => {
        this.isFailed = true;
        this.showError(error.message)
      }
    );

  }

  openAttestationSante() {
    window.open('https://www.alod.fr/wp-content/uploads/2022/04/INSCRIPTION-Questionnaire_de_sante.pdf', '_blank');
  }

  openCertifMed(activite: Activite) {
    if (activite.section?.type == "NON_COMPETITIVE") {
      window.open('https://cd.ufolep.org/vienne/vienne_d/data_1/pdf/ce/certificatmdicalufolep86.pdf', '_blank');
    } else {
      window.open('https://www.alod.fr/wp-content/uploads/2023/05/certif20232024.pdf', '_blank');
    }
  }

  openSurclassement() {
    window.open('https://www.alod.fr/wp-content/uploads/2023/05/Certificat-surclassement-2023-2024.pdf', '_blank');
  }



  deleteDoc(fileName: string) {
    if (!this.hasPersistedAdherent()) {
      return;
    }
    this.fileService.delete(this.adherent.id, fileName).subscribe(
      data => {
        this.adherent.documents = this.adherent.documents.filter(document => document !== fileName)
      },
      error => {
        this.isFailed = true;
        this.showError(error.message)
      }
    );
  }
  fillFiles() {
    if (!this.hasPersistedAdherent()) {
      return;
    }
    this.fileService.getAllFilesName(this.adherent.id).subscribe(data => {
      this.adherent.documents = data
    },
      error => {
        this.isFailed = true;
        this.showError(error.message)
      }
    );
  }
  openEditModal(doc: string) {
    if (!this.hasPersistedAdherent()) {
      return;
    }
    this.utilService.openModalPDF(doc, this.adherent.id).then((data) => {
      console.log(data)
      // on close
    }, (reason) => {
      console.log(reason)
      // on dismiss
    });
  }

  openAddPDFModal(adherent: Adherent) {
    if (!this.hasPersistedAdherent()) {
      this.showWarning("Enregistrez d'abord l'adhérent avant d'ajouter un document");
      return;
    }
    this.utilService.openModalPDF(undefined, this.adherent.id).then((data: Document) => {
      console.log(data)
      this.uploadPDF(data)
      // on close
    }, (reason) => {
      console.log(reason)
      // on dismiss
    });
  }

  downloadPDF(file: string) {
    if (!this.hasPersistedAdherent()) {
      return;
    }
    this.fileService.get(this.adherent.id, file).subscribe(res => {

      //window.open("data:application/pdf;base64," + data, '_self');
      let url = window.URL.createObjectURL(this.b64toBlob(res));
      let a = document.createElement('a');
      document.body.appendChild(a);
      a.setAttribute('style', 'display: none');
      a.href = url;
      a.download = file;
      a.click();
      window.URL.revokeObjectURL(url);
      a.remove();
    },
      error => {
        console.log('😢 Oh no!', error);
      });

  }


  b64toBlob(b64Data: string, contentType = 'application/pdf', sliceSize = 512): Blob {
    const byteCharacters = atob(b64Data);
    const byteArrays = [];

    for (let offset = 0; offset < byteCharacters.length; offset += sliceSize) {
      const slice = byteCharacters.slice(offset, offset + sliceSize);

      const byteNumbers = new Array(slice.length);
      for (let i = 0; i < slice.length; i++) {
        byteNumbers[i] = slice.charCodeAt(i);
      }

      const byteArray = new Uint8Array(byteNumbers);
      byteArrays.push(byteArray);
    }

    const blob = new Blob(byteArrays, { type: contentType });
    return blob;
  }

  uploadPDF(document: Document) {
    if (!document.file) {
      this.showError("Le fichier PDF n'a pas pu être lu");
      return;
    }
    if (!this.hasPersistedAdherent()) {
      this.showWarning("Enregistrez d'abord l'adhérent avant d'ajouter un document");
      return;
    }

    this.fileService.update(this.adherent.id, document.file).subscribe({
      next: () => {
        if (!this.adherent.documents.includes(document.nom)) {
          this.adherent.documents = [...this.adherent.documents, document.nom];
        }
        this.showSuccess("Le document a bien été ajouté");
      },
      error: (error) => {
        this.isFailed = true;
        this.showError(error.error?.message || error.message);
      }
    });
  }

  private hasPersistedAdherent(): boolean {
    return Number.isInteger(this.adherent?.id) && this.adherent.id > 0;
  }



  adhesionValide(adh: Adhesion): boolean {
    return adh.statutActuel.startsWith("Licence FFBB à compléter")
      || adh.statutActuel.startsWith("Validée")
      || adh.statutActuel.startsWith("Licence générée")
      || adh.statutActuel.startsWith("Retour Comité")
      || adh.statutActuel.startsWith("Licence T");
  }

  openAccordModal(accord: Accord, consultation: boolean) {

    this.utilService.openModal(
      accord.text, accord.title, true, accord.refusable ? true : false, consultation, "lg").then((reponse) => {
        console.log(reponse)
        // on close
      }, (reason) => {
        console.log(reason)
        // on dismiss
      });
  }


  suppressionAdhesionModal(adhesion: Adhesion) {
    this.utilService.openModal(
      "Vous êtes sur le point de supprimer l'adhesion de " + this.adherent.prenom + " au " +
      adhesion.activite?.nom + " " + adhesion.activite?.horaire, "Suppression de l'adhésion", true, true, false, "lg").then((data) => {
        console.log(data)
        this.acceptSupressAdhesion(adhesion);
        // on close
      }, (reason) => {
        console.log(reason)
        // on dismiss
      });
  }

  acceptSupressAdhesion(adhesion: Adhesion) {
    this.adhesionService.deleteAdhesion(adhesion.id).subscribe(
      data => {
        this.adherent.adhesions = this.adherent.adhesions.filter(adh => adh.id != adhesion.id)
        this.activitesListe.find(adh => adh.nom == adhesion.activite?.nom)!.horaires.find(hor => hor.id == adhesion.activite?.id)!.dejaInscrit = false
        this.showSuccess("Votre demande d'adhésion à bien été supprimée")
      },
      error => {
        this.isFailed = true;
        this.showError(error.message)
      }
    )
  }

  adherentEdit(adherent: Adherent) {
    adherent.edit = !adherent.edit
    if (adherent.edit) {
      this.adherentService.addVisite(adherent.id).subscribe({
        next: (response) => {
          console.log("adherent.edit")
        },
        error: (error) => {
          this.isFailed = true;
          this.showError(error.message)
        }
      });
    }
  }

  openConfirmModalAccordAdherent(adherent: Adherent, accord: Accord) {
    this.utilService.openModal(
      "Vous êtes sur le point de supprimer l'accord " + adherent.nom +
      " de " + adherent.prenom, "Suppression Accord", true, true, false, "lg").then((reponse) => {
        console.log(reponse)
        if (reponse == "accepter") {
          this.retraitAccord(adherent, accord)
        }
        // on close
      }, (reason) => {
        console.log(reason)
        // on dismiss
      });
  }


  cleaning(chaine: string) {
    return chaine?.toLowerCase().replaceAll(" ", "")
  }

  ajoutAccord(adherent: Adherent, nomAccord: string) {
    this.adherentService.addAccord(adherent.id, nomAccord).subscribe(
      data => {
        console.log(data)
        adherent.accords = data;
      },
      error => {
        this.isFailed = true;
        this.showError(error.message)
      }
    );
  }

  retraitAccord(adherent: Adherent, accord: Accord) {

    this.adherentService.removeAccord(adherent.id, accord.nom).subscribe(
      data => {
        adherent.accords = data;
      },
      error => {
        this.isFailed = true;
        this.showError(error.message)
      }
    );
  }

  ajoutAccordAdhesion(adhesion: Adhesion, nomAccord: string) {
    this.adhesionService.addAccord(adhesion.id, nomAccord).subscribe(
      data => {
        adhesion.accords = data.accords;
        adhesion.statutActuel = data.statutActuel
      },
      error => {
        this.isFailed = true;
        this.showError(error.message)
      }
    );
  }

  retraitAccordAdhesion(adhesion: Adhesion, accord: Accord) {
    this.adhesionService.removeAccord(adhesion.id, accord.nom).subscribe(
      data => {
        adhesion.accords = data;
      },
      error => {
        this.isFailed = true;
        this.showError(error.message)
      }
    );
  }


  addSurclassement(adhesion: Adhesion, surClassement: ActiviteCatalogue) {
    this.adhesionService.saveSurclassement(adhesion.id, surClassement.id).subscribe(
      data => {
        adhesion.surClassement = data.surClassement;
      },
      error => {
        this.isFailed = true;
        this.showError(error.message)
      }
    );
  }

  removeSurclassement(adhesion: Adhesion) {
    this.adhesionService.deleteSurclassement(adhesion.id).subscribe(
      data => {
        adhesion.surClassement = undefined;
      },
      error => {
        this.isFailed = true;
        this.showError(error.message)
      }
    );
  }


  regenerate(adherent: Adherent) {
    this.adherentService.regenerate(adherent.id).subscribe({
      next: (response) => {
        console.log(response)
        this.fillFiles();
        this.showSuccess("La régénération de l'attestation de l'adhérent est terminée")
      },
      error: (error) => {
        console.log(error)
        this.showError(error.error.message)
      }
    });

  }
}
