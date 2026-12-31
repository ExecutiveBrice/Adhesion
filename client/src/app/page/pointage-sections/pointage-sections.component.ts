import { Component, DestroyRef, OnInit, inject } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { HttpErrorResponse } from '@angular/common/http';
import { DatePipe, NgClass } from '@angular/common';
import { Router } from '@angular/router';
import { NgbModal } from '@ng-bootstrap/ng-bootstrap';
import { Subscription } from 'rxjs';
import { FaIconComponent } from '@fortawesome/angular-fontawesome';
import { faCheck, faChevronLeft, faChevronRight, faTriangleExclamation, faXmark } from '@fortawesome/free-solid-svg-icons';
import { registerApiViewRefresh } from 'src/app/_services/api-render.service';
import { UserService } from 'src/app/_services/user.service';
import { SeanceDuJour } from 'src/app/models/seance';
import { PresencesSeanceModalComponent } from 'src/app/template/presences-seance-modal/presences-seance-modal.component';

@Component({
  selector: 'app-pointage-sections',
  templateUrl: './pointage-sections.component.html',
  styleUrls: ['./pointage-sections.component.css'],
  imports: [DatePipe, FaIconComponent, NgClass]
})
export class PointageSectionsComponent implements OnInit {
  private readonly apiViewRefresh = registerApiViewRefresh();
  private readonly userService = inject(UserService);
  private readonly modalService = inject(NgbModal);
  private readonly router = inject(Router);
  private readonly destroyRef = inject(DestroyRef);
  private chargementSeances?: Subscription;

  seances: SeanceDuJour[] = [];
  dateSelectionnee = this.aujourdhui();
  isFailed = false;
  errorMessage = '';
  chargement = false;
  faCheck = faCheck;
  faXmark = faXmark;
  faTriangleExclamation = faTriangleExclamation;
  faChevronLeft = faChevronLeft;
  faChevronRight = faChevronRight;

  ngOnInit(): void {
    this.chargerSeances();
  }

  changerJour(nombreDeJours: number): void {
    const nouvelleDate = new Date(this.dateSelectionnee);
    nouvelleDate.setDate(nouvelleDate.getDate() + nombreDeJours);
    this.dateSelectionnee = nouvelleDate;
    this.chargerSeances();
  }

  allerAujourdhui(): void {
    this.dateSelectionnee = this.aujourdhui();
    this.chargerSeances();
  }

  ouvrirPresences(seance: SeanceDuJour): void {
    const modalRef = this.modalService.open(PresencesSeanceModalComponent, { centered: true, size: 'lg' });
    const modal = modalRef.componentInstance as PresencesSeanceModalComponent;
    modal.seance = seance;
    modal.chargerPresences = (seanceId: number) => this.userService.getPresencesPourLesSections(seanceId);
    modal.mettreAJourPresence = (seanceId: number, presenceId: number, presence: boolean) =>
      this.userService.updatePresencePourLesSections(seanceId, presenceId, presence);
    modal.enregistrerCommentaire = (seanceId: number, commentaire: string | null) =>
      this.userService.updateCommentaireSeancePourLesSections(seanceId, commentaire);
    modal.seanceMiseAJour.subscribe((seanceMiseAJour: SeanceDuJour) => this.remplacerSeance(seanceMiseAJour));
    modal.initialiser();
  }

  private remplacerSeance(seance: SeanceDuJour): void {
    const index = this.seances.findIndex(element => element.id === seance.id);
    if (index >= 0) this.seances[index] = seance;
  }

  libelleEtat(etat: SeanceDuJour['etatSeance']): string {
    return etat === 'REALISEE' ? 'Réalisée' : etat === 'ANNULEE' ? 'Annulée'
      : etat === 'MODIFIEE' ? 'Modifiée' : 'Programmée';
  }

  iconeEtat(etat: SeanceDuJour['etatSeance']) {
    return etat === 'REALISEE' ? this.faCheck : etat === 'ANNULEE' ? this.faXmark
      : etat === 'MODIFIEE' ? this.faTriangleExclamation : null;
  }

  private chargerSeances(): void {
    this.chargementSeances?.unsubscribe();
    this.seances = [];
    this.chargement = true;
    this.isFailed = false;
    this.errorMessage = '';
    this.chargementSeances = this.userService.getSeancesDuJourPourLesSections(this.dateParametre())
      .pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
        next: seances => {
          this.seances = seances;
          this.chargement = false;
        },
        error: (error: HttpErrorResponse) => {
          this.chargement = false;
          if (error.status === 403) {
            void this.router.navigate(['/profil']);
            return;
          }
          this.isFailed = true;
          this.errorMessage = error.error?.message || 'Impossible de charger les événements sélectionnés.';
        }
      });
  }

  private aujourdhui(): Date {
    const date = new Date();
    return new Date(date.getFullYear(), date.getMonth(), date.getDate());
  }

  private dateParametre(): string {
    const annee = this.dateSelectionnee.getFullYear();
    const mois = String(this.dateSelectionnee.getMonth() + 1).padStart(2, '0');
    const jour = String(this.dateSelectionnee.getDate()).padStart(2, '0');
    return `${annee}-${mois}-${jour}`;
  }
}
