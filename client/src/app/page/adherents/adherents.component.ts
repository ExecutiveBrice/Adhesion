import { Component, DestroyRef, OnInit, inject } from '@angular/core';
import { registerApiViewRefresh } from 'src/app/_services/api-render.service';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { AdherentService } from '../../_services/adherent.service';
import { ActiviteDropDown, Adherent } from 'src/app/models';
import { faPen, faUsersRays, faSkull, faUsers, faEnvelope, faCircleXmark, faCloudDownloadAlt, faBook, faScaleBalanced, faPencilSquare, faSquarePlus, faSquareMinus, faCircleCheck, faUserPlus } from '@fortawesome/free-solid-svg-icons';
import { NgbModal } from '@ng-bootstrap/ng-bootstrap';
import { TokenStorageService } from 'src/app/_services/token-storage.service';
import { Router } from '@angular/router';
import { Subject, Subscription, catchError, debounceTime, forkJoin, of } from 'rxjs';
import { AuthService } from 'src/app/_services/auth.service';
import { ParamService } from 'src/app/_services/param.service';
import { ManagedSection, SectionManagementService } from 'src/app/_services/section-management.service';
import { ExcelService } from 'src/app/_services/excel.service';
import { FilterAdhesionByPipe } from 'src/app/_helpers/filterAdhesion.pipe';
import { ActiviteCatalogue, ActiviteService } from 'src/app/_services/activite.service';
import { ActiviteNm1 } from 'src/app/models/activiteNm1';
import { TribuService } from 'src/app/_services/tribu.service';
import { ToastService } from '../../_services/toast.service';
import {AdherentFlat} from "../../models/adherentFlat";
import { FormsModule } from '@angular/forms';
import { NgbDropdown, NgbDropdownToggle, NgbDropdownMenu, NgbDropdownItem } from '@ng-bootstrap/ng-bootstrap/dropdown';
import { FaIconComponent } from '@fortawesome/angular-fontawesome';
import { OrderByPipe } from '../../_helpers/sort.pipe';
import { displayedRolesFor, roleIconFor } from '../../_helpers/role-icons';

@Component({
    selector: 'app-adherents',
    templateUrl: './adherents.component.html',
    styleUrls: ['./adherents.component.css'],
    imports: [FormsModule, NgbDropdown, NgbDropdownToggle, NgbDropdownMenu, NgbDropdownItem, FaIconComponent, OrderByPipe]
})
export class AdherentsComponent implements OnInit {
  readonly displayedRolesFor = displayedRolesFor;
  readonly roleIconFor = roleIconFor;
  private readonly apiViewRefresh = registerApiViewRefresh();
  private toastr = inject(ToastService);
  activiteService = inject(ActiviteService);
  tribuService = inject(TribuService);
  private authService = inject(AuthService);
  private adherentService = inject(AdherentService);
  private tokenStorageService = inject(TokenStorageService);
  private modalService = inject(NgbModal);
  private readonly sectionManagement = inject(SectionManagementService);
  paramService = inject(ParamService);
  router = inject(Router);

  faCircleCheck = faCircleCheck
  faCircleXmark = faCircleXmark
  faSquareMinus = faSquareMinus
  faSquarePlus = faSquarePlus
  faPen = faPen;
  faUsersRays = faUsersRays;
  faUsers = faUsers;
  faSkull = faSkull;
  faEnvelope = faEnvelope;
  faPencilSquare = faPencilSquare;
  adherents: AdherentFlat[] = [];
  page = 1;
  pageSize = 10;
  readonly pageSizes = [10, 20, 50, 100];
  totalElements = 0;
  totalPages = 0;
  searchTerm = '';
  activitySearchTerm = '';
  activityNm1SearchTerm = '';
  sections: Pick<ManagedSection, 'id' | 'nom'>[] = [];
  managedSections: ManagedSection[] = [];
  sectionFilter: number | 'managed' | null = null;
  sectionFiltersLoading = true;
  private readonly searchChanges = new Subject<void>();
  private readonly destroyRef = inject(DestroyRef);
  private pageRequest?: Subscription;

  loadder:boolean=true
  errorMessage = '';

  type: string = 'Mineur';
  showAdmin: boolean = false;

  activitesListe: ActiviteDropDown[] = [];
  activites: ActiviteCatalogue[] = []


  showError(message: string) {
    this.toastr.error("Une erreur est survenue, recharger la page et recommencez. si le problème persiste contactez l'administrateur<br />" + message, 'Erreur');
  }

  showSuccess(message: string) {
    this.toastr.info(message, 'Information');
  }

  ngOnInit(): void {
    const roles = this.tokenStorageService.getUser().roles;
    if (!roles) {
      void this.router.navigate(['login']);
      return;
    }
    this.showAdmin = roles.includes('ROLE_ADMIN');
    this.searchChanges.pipe(
      debounceTime(350),
      takeUntilDestroyed(this.destroyRef)
    ).subscribe(() => this.getAdherents(true));

    forkJoin({
      managed: this.sectionManagement.sections().pipe(catchError(() => {
        this.showError('Les sections confiées n’ont pas pu être chargées.');
        return of([]);
      })),
      all: this.paramService.getSections().pipe(catchError(() => {
        this.showError('La liste des sections n’a pas pu être chargée.');
        return of([]);
      }))
    }).pipe(takeUntilDestroyed(this.destroyRef)).subscribe(({ managed, all }) => {
      this.managedSections = managed;
      const sections = new Map<number, Pick<ManagedSection, 'id' | 'nom'>>();
      for (const section of [...all, ...managed]) {
        if (section.id != null) sections.set(section.id, { id: section.id, nom: section.nom });
      }
      this.sections = [...sections.values()];
      this.sectionFilter = managed.length > 1 ? 'managed' : (managed[0]?.id ?? null);
      this.sectionFiltersLoading = false;
      this.getAdherents();
    });

    if (this.showAdmin) {
      this.activiteService.fillObjects(this.activites, this.activitesListe, undefined);
    }
  }

  getAdherents(resetPage: boolean = false) {
    if (this.sectionFiltersLoading) return;
    if (resetPage) {
      this.page = 1;
    }
    const sectionIds = this.sectionFilter === 'managed'
      ? this.managedSections.map(section => section.id)
      : this.sectionFilter === null ? [] : [this.sectionFilter];
    this.pageRequest?.unsubscribe();
    this.loadder = true;
    this.pageRequest = this.adherentService.getPage(
      this.page - 1,
      this.pageSize,
      this.searchTerm.trim(),
      this.activitySearchTerm.trim(),
      this.activityNm1SearchTerm.trim(),
      !this.showAdmin,
      sectionIds
    ).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (data) => {
        this.adherents = data.content.sort((first, second) =>
          (first.nom || '').localeCompare(second.nom || '', 'fr', {sensitivity: 'base'}) ||
          (first.prenom || '').localeCompare(second.prenom || '', 'fr', {sensitivity: 'base'})
        );
        this.totalElements = data.totalElements;
        this.totalPages = data.totalPages;
        this.page = data.number + 1;
        this.loadder = false;
      },
      error: (error) => {
        console.log(error);
        this.loadder = false;
        if (error.status === 403) {
          this.adherents = [];
          this.totalElements = this.totalPages = 0;
          void this.router.navigate(['/profil']);
          return;
        }
        this.showError(error.error?.message || error.message);
      }
    });
  }

  onSearchChange() {
    this.searchChanges.next();
  }

  resetFilters() {
    this.searchTerm = '';
    this.activitySearchTerm = '';
    this.activityNm1SearchTerm = '';
    this.sectionFilter = null;
    this.getAdherents(true);
  }

  goToPage(targetPage: number) {
    if (targetPage < 1 || targetPage > this.totalPages || targetPage === this.page) {
      return;
    }
    this.page = targetPage;
    this.getAdherents();
  }

  onPageSizeChange() {
    this.getAdherents(true);
  }

  get firstResult(): number {
    return this.totalElements === 0 ? 0 : (this.page - 1) * this.pageSize + 1;
  }

  get lastResult(): number {
    return Math.min(this.page * this.pageSize, this.totalElements);
  }

  get visiblePages(): number[] {
    const windowSize = Math.min(4, this.totalPages);
    const start = Math.max(1, Math.min(this.page - 1, this.totalPages - windowSize + 1));
    return Array.from({length: windowSize}, (_, index) => start + index);
  }

  get showLeadingEllipsis(): boolean {
    return this.visiblePages[0] > 1;
  }

  get showTrailingEllipsis(): boolean {
    return this.visiblePages[this.visiblePages.length - 1] < this.totalPages;
  }

  accordsDetails(accords: string): { nom: string, etat: boolean }[] {
    return (accords || '')
      .split(/\r?\n/)
      .filter(accord => accord.trim().length > 0)
      .map(accord => ({
        nom: accord.replace(/\s+(true|false)$/, ''),
        etat: accord.trim().endsWith('true')
      }));
  }



  newUser: string = ""
  openModalAddUser(targetModal: any) {
    this.modalService.open(targetModal, {
      centered: true,
      backdrop: 'static'
    });
  }

  dismiss() {
    this.modalService.dismissAll();
  }


  onSubmitAddUser(email: string) {
    this.modalService.dismissAll();

    this.authService.registerAnonymous(email).subscribe({
      next: (adherent) => {

        let activitesNm1: ActiviteNm1[] = []
        this.activitesListe.forEach(activiteMineur => {
          if (activiteMineur.selected) {
            let activiteNm1 = new ActiviteNm1();
            activiteNm1.nom = activiteMineur.nom
            activiteNm1.horaire = this.type
            activiteNm1.tribu = adherent.tribu
            activitesNm1.push(activiteNm1)
          }
        })

        this.showSuccess("L'adhérent " + adherent.user.username + " à bien été créé")
        this.tribuService.addActivitesNm1(adherent.tribu.uuid, activitesNm1).subscribe({
          next: (response) => {
            console.log(response)

            this.router.navigate(['profil', adherent.tribu.uuid], { queryParams: { adherentId: adherent.id } });
          },
          error: (error) => {
            console.log(error)
            this.showError(error.error.message)
          }
        });


      },
      error: (error) => {
        if (error.s)
          console.log(error)
        this.showError(error.error.message)
      }
    });

  }

  opennewTab(page: string) {
    window.open(page, '_blank');
  }





}
