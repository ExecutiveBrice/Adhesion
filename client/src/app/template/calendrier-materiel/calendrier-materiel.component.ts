import { Component, DestroyRef, TemplateRef, computed, effect, inject, input, output, signal, untracked } from '@angular/core';
import { FaIconComponent } from '@fortawesome/angular-fontawesome';
import { faTriangleExclamation } from '@fortawesome/free-solid-svg-icons';
import { DatePipe } from '@angular/common';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { NgbModal } from '@ng-bootstrap/ng-bootstrap';
import { Subscription } from 'rxjs';
import { MaterielService } from '../../_services/materiel.service';
import { StatutEmpruntService } from '../../_services/statut-emprunt.service';
import { TokenStorageService } from '../../_services/token-storage.service';
import { EmpruntCalendrierMateriel, EmpruntMateriel, EvenementMateriel, Materiel } from '../../models/materiel';

interface EntreeEvenement {
  evenement: EvenementMateriel;
  emprunts: EmpruntCalendrierMateriel[];
}

interface JourCalendrier {
  iso: string;
  numero: number;
  libelle: string;
  evenements: EntreeEvenement[];
}

@Component({
  selector: 'app-calendrier-materiel',
  imports: [DatePipe, FaIconComponent],
  templateUrl: './calendrier-materiel.component.html',
  styleUrls: ['./calendrier-materiel.component.css']
})
export class CalendrierMaterielComponent {
  readonly faTriangleExclamation = faTriangleExclamation;
  private readonly service = inject(MaterielService);
  private readonly modal = inject(NgbModal);
  private readonly destroyRef = inject(DestroyRef);
  readonly utilisateur = inject(TokenStorageService).getUser();
  readonly statutEmprunt = inject(StatutEmpruntService);
  // Une nouvelle liste signale aussi une création, une restitution ou une modification du matériel.
  readonly materiels = input<Materiel[]>([]);
  readonly operationEnCours = input(false);
  readonly afficherMateriel = output<EmpruntCalendrierMateriel>();
  readonly annulerReservation = output<EmpruntCalendrierMateriel>();
  readonly restituerEmprunt = output<EmpruntCalendrierMateriel>();
  private readonly evenements = signal<EntreeEvenement[]>([]);
  readonly evenementSelectionne = signal<EntreeEvenement | null>(null);
  readonly chargement = signal(true);
  readonly erreur = signal('');
  readonly joursSemaine = ['Lun', 'Mar', 'Mer', 'Jeu', 'Ven', 'Sam', 'Dim'];
  private readonly decalageMois = signal(0);
  private readonly premierMois = computed(() => {
    const aujourdHui = this.date(this.statutEmprunt.dateCourante);
    return new Date(aujourdHui.getFullYear(), aujourdHui.getMonth() + this.decalageMois(), 1);
  });
  private requete?: Subscription;

  readonly mois = computed(() => {
    const debut = this.premierMois();
    const entrees = this.evenements();
    return [0, 1].map(decalage => {
      const premier = new Date(debut.getFullYear(), debut.getMonth() + decalage, 1);
      const nombreJours = new Date(premier.getFullYear(), premier.getMonth() + 1, 0).getDate();
      const jours: (JourCalendrier | null)[] = Array.from({ length: (premier.getDay() + 6) % 7 }, () => null);
      for (let numero = 1; numero <= nombreJours; numero++) {
        const date = new Date(premier.getFullYear(), premier.getMonth(), numero);
        const iso = this.iso(date);
        jours.push({ iso, numero,
          libelle: new Intl.DateTimeFormat('fr-FR', { weekday: 'long', day: 'numeric', month: 'long', year: 'numeric' }).format(date),
          evenements: entrees.filter(({ evenement }) =>
            evenement.debut.slice(0, 10) <= iso && new Date(`${evenement.fin}Z`) > new Date(iso))
        });
      }
      while (jours.length % 7) jours.push(null);
      return { iso: this.iso(premier), libelle: new Intl.DateTimeFormat('fr-FR', { month: 'long', year: 'numeric' }).format(premier), jours };
    });
  });

  constructor() {
    effect(() => {
      this.materiels();
      this.premierMois();
      untracked(() => this.charger());
    });
  }

  changerMois(decalage: number): void {
    this.decalageMois.update(valeur => valeur + decalage);
  }

  ouvrirEvenement(entree: EntreeEvenement, contenu: TemplateRef<unknown>): void {
    this.evenementSelectionne.set(entree);
    this.modal.open(contenu, {
      centered: true, scrollable: true, size: 'lg', ariaLabelledBy: 'detail-evenement-materiel-title'
    });
  }

  charger(): void {
    const date = this.premierMois();
    this.requete?.unsubscribe();
    this.chargement.set(true);
    this.erreur.set('');
    this.requete = this.service.getCalendrier(
      this.iso(new Date(date.getFullYear(), date.getMonth(), 1)),
      this.iso(new Date(date.getFullYear(), date.getMonth() + 2, 0))
    ).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: emprunts => {
        const groupes = new Map<number, EntreeEvenement>();
        for (const entree of emprunts) {
          const { evenement, horsService, dateAnnulation } = entree.emprunt;
          if (!evenement || horsService != null || dateAnnulation) continue;

          let groupe = groupes.get(evenement.id);
          if (!groupe) {
            groupe = { evenement, emprunts: [] };
            groupes.set(evenement.id, groupe);
          }
          groupe.emprunts.push(entree);
        }
        const evenements = Array.from(groupes.values()).sort((a, b) =>
          a.evenement.debut.localeCompare(b.evenement.debut)
          || a.evenement.nom.localeCompare(b.evenement.nom, 'fr'));
        for (const evenement of evenements) {
          evenement.emprunts.sort((a, b) => a.materielNom.localeCompare(b.materielNom, 'fr'));
        }
        this.evenements.set(evenements);
        this.chargement.set(false);
      },
      error: () => {
        this.evenements.set([]);
        this.erreur.set('Le calendrier des événements n’a pas pu être chargé.');
        this.chargement.set(false);
      }
    });
  }

  statutCalendrier(emprunt: EmpruntMateriel): 'Terminé' | 'En dépassement' | 'Programmé' | 'En cours' {
    const statut = this.statutEmprunt.statut(emprunt);
    if (statut === 'Rapporté') return 'Terminé';
    if (statut === 'À venir') return 'Programmé';
    return emprunt.dateFinPrevue && emprunt.dateFinPrevue < this.statutEmprunt.dateCourante
      ? 'En dépassement' : 'En cours';
  }

  private date(iso: string): Date { return new Date(`${iso}T12:00:00`); }
  private iso(date: Date): string {
    return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}-${String(date.getDate()).padStart(2, '0')}`;
  }
}
