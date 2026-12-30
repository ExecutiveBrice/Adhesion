import { Component, computed, DestroyRef, inject, signal, TemplateRef } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { TokenStorageService } from './_services/token-storage.service';
import { ParamService } from './_services/param.service';
import { ParamTransmissionService } from './_services/transmission.service';
import { ToastService } from './_services/toast.service';
import { registerApiViewRefresh } from './_services/api-render.service';
import { NavigationEnd, Router, RouterLinkActive, RouterLink, RouterOutlet } from '@angular/router';
import { NgbModal } from '@ng-bootstrap/ng-bootstrap';
import { NgbDropdown, NgbDropdownToggle, NgbDropdownMenu, NgbDropdownItem, NgbDropdownButtonItem } from '@ng-bootstrap/ng-bootstrap/dropdown';
import { Adherent, ERole } from './models';
import { TribuService } from './_services/tribu.service';
import { SessionNavigationService } from './_services/session-navigation.service';
import { NgbToast } from '@ng-bootstrap/ng-bootstrap/toast';
import { ToastCountdownDirective } from './_directives/toast-countdown.directive';
import { PwaService } from './_services/pwa.service';
import { AuthService } from './_services/auth.service';
import { LoginPageService } from './_services/login-page.service';
import { peutCreerEvenementMateriel } from './_helpers/materiel.guard';
import { catchError, EMPTY, filter, Subscription } from 'rxjs';
import { ShopCartLinkComponent } from './shop/components/shop-cart-link.component';
import { ShopApiService } from './shop/services/shop-api.service';
import { FaIconComponent } from '@fortawesome/angular-fontawesome';
import {
  faBoxOpen,
  faCalculator,
  faCalendarCheck,
  faCalendarDays,
  faChartColumn,
  faClipboardList,
  faEnvelope,
  faGear,
  faIdCard,
  faPeopleGroup,
  faPersonRunning,
  faReceipt,
  faRightFromBracket,
  faRightToBracket,
  faStore,
  faUserPlus,
  faUsers
} from '@fortawesome/free-solid-svg-icons';


@Component({
    selector: 'app-root',
    templateUrl: './app.component.html',
    styleUrls: ['./app.component.css'],
    imports: [FaIconComponent, ShopCartLinkComponent, RouterLinkActive, RouterLink, RouterOutlet, NgbToast, ToastCountdownDirective,
      NgbDropdown, NgbDropdownToggle, NgbDropdownMenu, NgbDropdownItem, NgbDropdownButtonItem]
})
export class AppComponent {
  private readonly apiViewRefresh = registerApiViewRefresh();
  readonly toastService = inject(ToastService);
  readonly pwaService = inject(PwaService);
  readonly loginPage = inject(LoginPageService);
  readonly loginIcon = faRightToBracket;
  readonly registerIcon = faUserPlus;
  readonly logoutIcon = faRightFromBracket;
  readonly adminIcon = faGear;
  readonly activitiesIcon = faPersonRunning;
  readonly membersIcon = faUsers;
  readonly membershipsIcon = faIdCard;
  readonly mailingIcon = faEnvelope;
  readonly registrationListIcon = faClipboardList;
  readonly reportingIcon = faChartColumn;
  readonly equipmentIcon = faBoxOpen;
  readonly ordersIcon = faReceipt;
  readonly shopManagementIcon = faStore;
  readonly groupsIcon = faPeopleGroup;
  readonly sessionsIcon = faCalendarDays;
  readonly secretariatSessionsIcon = faCalendarCheck;
  readonly accountingIcon = faCalculator;
  private readonly router = inject(Router);
  private readonly currentUrl = signal(this.router.url);
  readonly isLoginPage = computed(() => ['/', '/login'].includes(this.currentUrl().split(/[?#]/)[0]));
  transmissionService = inject(ParamTransmissionService);
  private paramService = inject(ParamService);
  readonly showBoutique = this.paramService.showBoutique;
  private tokenStorageService = inject(TokenStorageService);
  private authService = inject(AuthService);
  private readonly tribuService = inject(TribuService);
  private readonly sessionNavigation = inject(SessionNavigationService);
  private readonly modalService = inject(NgbModal);
  readonly tribeMembers = signal<Adherent[]>([]);
  readonly activeMember = computed(() => this.tribeMembers().find(member => member.user?.id === this.userId));
  readonly loadingMembers = signal(false);
  readonly membersError = signal(false);
  readonly switchingMember = signal(false);
  readonly switchError = signal(false);
  private membersSubscription?: Subscription;
  private userId?: number;
  private readonly shopApi = inject(ShopApiService);
  private readonly destroyRef = inject(DestroyRef);
  private shopOrdersSubscription?: Subscription;
  readonly hasShopOrders = signal(false);

  private roles: string[] = [];
  isLoggedIn = false;
  showAdmin = false;
  showBureau = false;
  showMembreCA = false;
  showMateriel = false;
  showResponsableBoutique = false;
  showSecretaire = false;
  showProf=false;
  showReferent=false;
  showSeances=false;
  showComptable=false;
  username?: string;
  maintenance: Boolean = false

  constructor() {
    this.router.events.pipe(
      filter(event => event instanceof NavigationEnd),
      takeUntilDestroyed()
    ).subscribe(() => {
      this.currentUrl.set(this.router.url);
      this.updateSession();
    });
    this.tokenStorageService.sessionChanges$
      .pipe(takeUntilDestroyed())
      .subscribe(() => {
        const previousUserId = this.userId;
        this.updateSession();
        if (this.isLoggedIn) {
          if (previousUserId === this.userId) {
            window.location.reload();
          } else {
            this.sessionNavigation.reloadMemberHome();
          }
        } else {
          void this.router.navigate(['/login'], { replaceUrl: true });
        }
      });
  }

  ngOnInit(): void {
    this.currentUrl.set(this.router.url);
    this.updateSession();

    this.paramService.getAllBoolean().pipe(catchError(() => EMPTY)).subscribe();

    this.paramService.isClose().subscribe({
      next: data => this.maintenance = data,
      error: () => this.maintenance = true
    });
  }

  openLogin(view: 'connexion' | 'inscription'): void {
    this.loginPage.view.set(view);
    if (!this.isLoginPage()) {
      void this.router.navigate(['/login'], { queryParams: { view } });
    }
  }

  private updateSession(): void {
    this.isLoggedIn = !!this.tokenStorageService.getToken();
    const user = this.isLoggedIn ? this.tokenStorageService.getUser() : {};
    if (this.userId !== user.id) {
      this.userId = user.id;
      this.membersSubscription?.unsubscribe();
      this.tribeMembers.set([]);
      this.loadingMembers.set(false);
      this.membersError.set(false);
      if (this.userId && !this.tokenStorageService.isTokenExpired()) {
        this.loadTribeMembers();
      }
    }
    this.roles = user.roles ?? [];

    this.showAdmin = this.roles.includes('ROLE_ADMIN');
    this.showBureau = this.roles.includes('ROLE_BUREAU');
    this.showMembreCA = this.roles.includes('ROLE_MEMBRECA');
    this.showMateriel = peutCreerEvenementMateriel(this.roles);
    this.showResponsableBoutique = this.roles.includes('ROLE_RESPONSABLE_BOUTIQUE');
    this.showSecretaire = this.roles.includes('ROLE_SECRETAIRE');
    this.showProf = this.roles.includes('ROLE_ENCADRANT');
    this.showReferent = this.roles.includes('ROLE_REFERENT');
    this.showSeances = this.showProf || this.showReferent;
    this.showComptable = this.roles.includes('ROLE_COMPTABLE');
    this.username = user.username;
    this.refreshShopOrders();
  }

  memberName(member?: Adherent): string {
    return [member?.prenom, member?.nom].filter(Boolean).join(' ') || this.username || 'Mon compte';
  }

  memberInitials(member?: Adherent): string {
    return [member?.prenom, member?.nom]
      .map(name => Array.from(name?.trim() || '')[0] || '')
      .join('').toLocaleUpperCase('fr-FR');
  }

  memberAvatar(member?: Adherent): string {
    if (!member?.genre) return 'assets/nouveau.png';
    const female = member.genre === 'Féminin';
    return 'assets/' + (member.mineur ? (female ? 'fille' : 'garcon') : (female ? 'femme' : 'homme')) + '.png';
  }

  loadTribeMembers(): void {
    if (!this.isLoggedIn || this.loadingMembers()) return;
    this.loadingMembers.set(true);
    this.membersError.set(false);
    this.membersSubscription = this.tribuService.getConnected().pipe(
      takeUntilDestroyed(this.destroyRef)
    ).subscribe({
      next: tribe => {
        this.tribeMembers.set(tribe.adherents ?? []);
        this.loadingMembers.set(false);
      },
      error: () => {
        this.membersError.set(true);
        this.loadingMembers.set(false);
      }
    });
  }

  requiresPassword(member: Adherent): boolean {
    return member.user?.roles?.some(role => role !== ERole.ROLE_USER) ?? false;
  }

  selectMember(member: Adherent, passwordDialog: TemplateRef<unknown>): void {
    if (this.switchingMember() || !member.user || member.id === this.activeMember()?.id) return;
    this.switchError.set(false);
    if (this.requiresPassword(member)) {
      this.modalService.open(passwordDialog, {
        centered: true,
        ariaLabelledBy: 'member-password-title',
        beforeDismiss: () => !this.switchingMember()
      });
    } else {
      this.switchMember(member);
    }
  }

  switchMember(member: Adherent, password?: string): void {
    if (this.switchingMember()) return;
    this.switchingMember.set(true);
    this.switchError.set(false);
    this.authService.switchMember(member.id, password).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: () => this.sessionNavigation.reloadMemberHome(),
      error: () => {
        this.switchingMember.set(false);
        this.switchError.set(true);
        if (password === undefined) {
          this.toastService.error('Impossible de changer d’adhérent.', 'Changement d’adhérent');
        }
      }
    });
  }

  private refreshShopOrders(): void {
    this.shopOrdersSubscription?.unsubscribe();
    this.hasShopOrders.set(false);
    if (!this.isLoggedIn || this.tokenStorageService.isTokenExpired()) return;
    this.shopOrdersSubscription = this.shopApi.orders().pipe(
      takeUntilDestroyed(this.destroyRef)
    ).subscribe({
      next: orders => this.hasShopOrders.set(orders.length > 0),
      error: () => this.hasShopOrders.set(false)
    });
  }


  logout(): void {
    this.authService.logout().subscribe();
    this.updateSession();
    void this.router.navigate(['/login'], { replaceUrl: true });
  }
}
