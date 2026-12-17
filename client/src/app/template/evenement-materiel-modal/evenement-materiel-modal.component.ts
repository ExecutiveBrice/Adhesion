import { Component, DestroyRef, OnInit, inject } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { NgbActiveModal } from '@ng-bootstrap/ng-bootstrap';
import { FaIconComponent } from '@fortawesome/angular-fontawesome';
import { faTriangleExclamation } from '@fortawesome/free-solid-svg-icons';
import { DisponibiliteMateriel, OrganisateurEvenement } from '../../models/materiel';
import { SalleConfiguration } from '../../models/salle';
import { MaterielService } from '../../_services/materiel.service';
import { ParamService } from '../../_services/param.service';
import { registerApiViewRefresh } from '../../_services/api-render.service';
import { AdherentSearchDropdownComponent } from '../adherent-search-dropdown/adherent-search-dropdown.component';

@Component({
  selector: 'app-evenement-materiel-modal',
  imports: [FormsModule, FaIconComponent, AdherentSearchDropdownComponent],
  templateUrl: './evenement-materiel-modal.component.html'
})
export class EvenementMaterielModalComponent implements OnInit {
  private readonly apiViewRefresh = registerApiViewRefresh();
  private readonly service = inject(MaterielService);
  private readonly paramService = inject(ParamService);
  private readonly destroyRef = inject(DestroyRef);
  readonly activeModal = inject(NgbActiveModal);
  readonly faTriangleExclamation = faTriangleExclamation;
  readonly quantiteMax = 2_147_483_647;
  readonly horaires = Array.from({ length: 48 }, (_, index) =>
    `${String(Math.floor(index / 2)).padStart(2, '0')}:${index % 2 ? '30' : '00'}`);

  nom = '';
  description = '';
  organisateurId: number | null = null;
  organisateurs: OrganisateurEvenement[] = [];
  chargementOrganisateurs = false;
  erreurOrganisateurs = false;
  dateDebut = '';
  heureDebut = '09:00';
  dateFin = '';
  heureFin = '10:00';
  etapeMateriel = false;
  chargement = false;
  enregistrement = false;
  disponibilitesObsoletes = false;
  erreur = '';
  salles: SalleConfiguration[] = [];
  salleId: number | null = null;
  chargementSalles = false;
  erreurSalles = false;
  materiels: DisponibiliteMateriel[] = [];
  quantites: Record<number, number | null> = {};

  ngOnInit(): void {
    this.chargerOrganisateurs();
    this.chargerSalles();
  }

  chargerOrganisateurs(): void {
    this.chargementOrganisateurs = true;
    this.erreurOrganisateurs = false;
    this.service.getOrganisateursEvenement().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: organisateurs => {
        this.organisateurs = organisateurs;
        if (!organisateurs.some(({ id }) => id === this.organisateurId)) this.organisateurId = null;
        this.chargementOrganisateurs = false;
      },
      error: () => {
        this.erreurOrganisateurs = true;
        this.chargementOrganisateurs = false;
      }
    });
  }

  chargerSalles(): void {
    this.chargementSalles = true;
    this.erreurSalles = false;
    this.paramService.getSalles().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: salles => {
        this.salles = salles;
        this.chargementSalles = false;
      },
      error: () => {
        this.erreurSalles = true;
        this.chargementSalles = false;
      }
    });
  }

  get debut(): string { return `${this.dateDebut}T${this.heureDebut}`; }
  get fin(): string { return `${this.dateFin}T${this.heureFin}`; }

  get informationsValides(): boolean {
    return !!(this.nom.trim() && this.dateDebut && this.dateFin && this.debut < this.fin)
      && !this.chargementOrganisateurs && !this.erreurOrganisateurs && !!this.organisateurSelectionne;
  }

  get organisateurSelectionne(): OrganisateurEvenement | undefined {
    return this.organisateurs.find(({ id }) => id === this.organisateurId);
  }

  get selectionValide(): boolean {
    return (this.salleId !== null || this.materiels.some(materiel => (this.quantites[materiel.id] ?? 0) > 0))
      && this.materiels.every(materiel => {
        const quantite = this.quantites[materiel.id] ?? 0;
        return Number.isInteger(quantite) && quantite >= 0 && quantite <= this.quantiteMax;
      });
  }

  get salleSelectionnee(): SalleConfiguration | undefined {
    return this.salles.find(salle => salle.id === this.salleId);
  }

  enConflit(materiel: DisponibiliteMateriel): boolean {
    return (this.quantites[materiel.id] ?? 0) > materiel.quantiteDisponible;
  }

  get materielsEnConflit(): string {
    return this.materiels.filter(materiel => this.enConflit(materiel)).map(materiel => materiel.nom).join(', ');
  }

  choisirMateriel(): void {
    if (!this.informationsValides || this.chargement || this.enregistrement) return;
    this.chargement = true;
    this.erreur = '';
    this.service.getDisponibilites(this.debut, this.fin).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: materiels => {
        this.materiels = materiels;
        this.quantites = Object.fromEntries(materiels.map(({ id }) => [id, this.quantites[id] ?? 0]));
        this.etapeMateriel = true;
        this.disponibilitesObsoletes = false;
        this.chargement = false;
      },
      error: response => {
        this.chargement = false;
        this.erreur = response.error?.detail || 'Les disponibilités n’ont pas pu être chargées. Réessayez.';
      }
    });
  }

  precedent(): void {
    this.etapeMateriel = false;
    this.erreur = '';
    this.chargerOrganisateurs();
  }

  creerEvenement(): void {
    if (this.organisateurId === null || !this.informationsValides || !this.etapeMateriel || !this.selectionValide
      || this.disponibilitesObsoletes || this.chargement || this.enregistrement) return;
    this.enregistrement = true;
    this.erreur = '';
    const materiels = this.materiels.map(({ id }) => ({ materielId: id, quantite: this.quantites[id] ?? 0 }))
      .filter(({ quantite }) => quantite > 0);
    this.service.creerEvenement({
      nom: this.nom.trim(), description: this.description.trim(), organisateurId: this.organisateurId,
      debut: this.debut, fin: this.fin, salleId: this.salleId ?? undefined, materiels
    }).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: materielsModifies => this.activeModal.close(materielsModifies),
      error: response => {
        this.enregistrement = false;
        this.disponibilitesObsoletes = response.status === 404;
        this.erreur = response.error?.detail || 'L’événement n’a pas pu être créé. Réessayez.';
      }
    });
  }
}
