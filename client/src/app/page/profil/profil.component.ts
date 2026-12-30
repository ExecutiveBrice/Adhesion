import { Component, DestroyRef, OnInit, inject } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router } from '@angular/router';
import { forkJoin, of, Subscription } from 'rxjs';
import { ParamService } from '../../_services/param.service';
import { registerApiViewRefresh } from '../../_services/api-render.service';
import { TokenStorageService } from '../../_services/token-storage.service';
import { TribuService } from '../../_services/tribu.service';
import { Accord, Adherent, Tribu, User } from '../../models';
import { UserComponent } from '../../template/user/user.component';

@Component({
  selector: 'app-profil',
  imports: [UserComponent],
  templateUrl: './profil.component.html'
})
export class ProfilComponent implements OnInit {
  private readonly apiViewRefresh = registerApiViewRefresh();
  private readonly tribuService = inject(TribuService);
  private readonly tokenStorage = inject(TokenStorageService);
  private readonly destroyRef = inject(DestroyRef);
  private readonly paramService = inject(ParamService);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  readonly nouveau = this.route.snapshot.data['nouveau'] === true;

  private chargementProfil?: Subscription;

  tribu?: Tribu;
  adherent?: Adherent;
  chargement = true;
  erreur = '';

  ouvrirAdherentCree(adherentId: number): void {
    void this.router.navigate(['/profil'], { queryParams: { adherentId }, replaceUrl: true });
  }

  ngOnInit(): void {
    this.route.queryParamMap
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe(() => this.chargerProfil());
  }

  chargerProfil(): void {
    this.chargementProfil?.unsubscribe();
    this.chargement = true;
    this.erreur = '';
    this.adherent = undefined;
    const user = this.tokenStorage.getUser();
    const userId = user.id;
    const adherentId = this.route.snapshot.queryParamMap.get('adherentId');
    this.chargementProfil = forkJoin({
      tribu: this.tribuService.getConnected(),
      textes: this.nouveau ? this.paramService.getAllText() : of([])
    }).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: ({ tribu, textes }) => {
        if (!tribu?.adherents) {
          this.chargement = false;
          this.erreur = 'Aucune tribu associée à votre compte.';
          return;
        }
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
            : tribu.adherents.find(adherent => adherent.user?.id === userId);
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
}
