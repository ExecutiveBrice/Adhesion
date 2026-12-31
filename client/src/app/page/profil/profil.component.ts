import { Component, DestroyRef, OnInit, inject } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { catchError, combineLatest, forkJoin, map, of, Subscription, switchMap } from 'rxjs';
import { ParamService } from '../../_services/param.service';
import { registerApiViewRefresh } from '../../_services/api-render.service';
import { TokenStorageService } from '../../_services/token-storage.service';
import { TribuService } from '../../_services/tribu.service';
import { SectionManagementService } from '../../_services/section-management.service';
import { AdherentService } from '../../_services/adherent.service';
import { Accord, Adherent, Tribu, User } from '../../models';
import { UserComponent } from '../../template/user/user.component';

@Component({
  selector: 'app-profil',
  imports: [UserComponent, RouterLink],
  templateUrl: './profil.component.html'
})
export class ProfilComponent implements OnInit {
  private readonly apiViewRefresh = registerApiViewRefresh();
  private readonly tribuService = inject(TribuService);
  private readonly sectionManagement = inject(SectionManagementService);
  private readonly adherentService = inject(AdherentService);
  private readonly tokenStorage = inject(TokenStorageService);
  private readonly destroyRef = inject(DestroyRef);
  private readonly paramService = inject(ParamService);
  private readonly route = inject(ActivatedRoute);
  readonly nouveau = this.route.snapshot.data['nouveau'] === true;

  private chargementProfil?: Subscription;

  tribu?: Tribu;
  adherent?: Adherent;
  chargement = true;
  erreur = '';
  sectionIds: number[] = [];
  profilTiers = false;

  ngOnInit(): void {
    combineLatest([this.route.paramMap, this.route.queryParamMap])
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe(() => this.chargerProfil());
  }

  chargerProfil(): void {
    this.chargementProfil?.unsubscribe();
    this.chargement = true;
    this.erreur = '';
    this.adherent = undefined;
    this.sectionIds = [];
    this.profilTiers = false;
    const ficheId = this.route.snapshot.paramMap.get('ficheId');
    if (ficheId) {
      this.chargerFiche(Number(ficheId));
      return;
    }
    const user = this.tokenStorage.getUser();
    const userId = user.id;
    const tribuUuid = this.route.snapshot.paramMap.get('tribuUuid');
    const adherentId = this.route.snapshot.queryParamMap.get('adherentId');
    const admin = user.roles?.includes('ROLE_ADMIN');
    const consultationGlobale = admin || user.roles?.includes('ROLE_MEMBRECA');
    const affectations = this.sectionManagement.sections().pipe(catchError(() => of([])));
    this.chargementProfil = forkJoin({
      profil: affectations.pipe(switchMap(sections => {
        const consultationTribu = !!tribuUuid && (consultationGlobale || sections.length > 0);
        const request = consultationTribu ? this.tribuService.getTribuByUuid(tribuUuid) : this.tribuService.getConnected();
        return request.pipe(map(tribu => ({ tribu, sections, consultationTribu })));
      })),
      textes: this.nouveau ? this.paramService.getAllText() : of([])
    }).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: ({ profil: { tribu, sections, consultationTribu }, textes }) => {
        if (!tribu || (tribuUuid && tribu.uuid !== tribuUuid)) {
          this.chargement = false;
          this.erreur = 'Ce profil adhérent est inaccessible.';
          return;
        }
        this.sectionIds = sections.map(section => section.id);
        this.profilTiers = !!consultationTribu && !admin
          && !tribu.adherents.some(adherent => userId != null && adherent.user?.id === userId);
        this.tribu = tribu;
        if (this.nouveau) {
          const adherent = new Adherent();
          adherent.user = new User();
          adherent.mineur = false;
          adherent.completAdhesion = false;
          adherent.tribuId = tribu.uuid;
          adherent.activitesNm1 = [];
          adherent.accords = [
            Object.assign(new Accord(), {
              nom: 'RGPD', title: 'RGPD', refusable: false, etat: true,
              text: textes.find(texte => texte.paramName === 'RGPD')?.paramValue ?? '',
              valide: "J'accepte l'utilisation de mes données personnelles"
            }),
            Object.assign(new Accord(), {
              nom: 'DroitImage', title: 'DroitImage', refusable: true, etat: true,
              text: textes.find(texte => texte.paramName === 'DroitImage')?.paramValue ?? '',
              valide: "J'accepte l'utilisation de mon image",
              refus: "Je refuse l'utilisation de mon image"
            })
          ];
          tribu.adherents.push(adherent);
          this.adherent = adherent;
        } else {
          this.adherent = adherentId
            ? tribu.adherents.find(adherent => adherent.id === Number(adherentId))
            : tribu.adherents.find(adherent => adherent.user?.id === userId)
              ?? (consultationTribu ? tribu.adherents[0] : undefined);
        }
        this.chargement = false;
        if (!this.adherent) {
          this.erreur = 'Aucun profil adhérent associé à votre compte.';
        }
      },
      error: () => {
        this.chargement = false;
        this.erreur = 'Impossible de charger votre profil. Veuillez réessayer.';
      }
    });
  }

  private chargerFiche(adherentId: number): void {
    this.chargementProfil = forkJoin({
      adherent: this.adherentService.getEditableProfile(adherentId),
      sections: this.sectionManagement.sections()
    }).pipe(
      switchMap(({ adherent, sections }) => {
        const uuid = adherent.tribu?.uuid;
        if (uuid) {
          return this.tribuService.getTribuByUuid(uuid).pipe(map(tribu => ({ adherent, tribu, sections })));
        }
        const tribu = new Tribu();
        tribu.adherents = adherent.representant ? [adherent, adherent.representant] : [adherent];
        return of({ adherent, tribu, sections });
      }),
      takeUntilDestroyed(this.destroyRef)
    ).subscribe({
      next: ({ adherent, tribu, sections }) => {
        this.adherent = adherent;
        this.tribu = tribu;
        this.sectionIds = sections.map(section => section.id);
        const user = this.tokenStorage.getUser();
        this.profilTiers = !user.roles?.includes('ROLE_ADMIN')
          && !tribu.adherents.some(member => user.id != null && member.user?.id === user.id);
        this.chargement = false;
      },
      error: () => {
        this.chargement = false;
        this.erreur = 'Impossible de charger ce profil adhérent.';
      }
    });
  }
}
