import { Component, computed, input, output, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { NgbDropdown, NgbDropdownItem, NgbDropdownMenu, NgbDropdownToggle } from '@ng-bootstrap/ng-bootstrap/dropdown';

export interface AdherentRecherche {
  id: number;
  nom: string;
  identifiant?: string;
}

@Component({
  selector: 'app-adherent-search-dropdown',
  imports: [FormsModule, NgbDropdown, NgbDropdownItem, NgbDropdownMenu, NgbDropdownToggle],
  templateUrl: './adherent-search-dropdown.component.html',
  styleUrl: './adherent-search-dropdown.component.css'
})
export class AdherentSearchDropdownComponent {
  readonly dropdownId = input.required<string>();
  readonly libelle = input.required<string>();
  readonly adherents = input.required<readonly AdherentRecherche[]>();
  readonly disabled = input(false);
  readonly menuContainer = input<'body' | null>(null);
  readonly placeholderRecherche = input('Rechercher par nom');
  readonly selection = output<AdherentRecherche>();
  readonly recherche = signal('');

  readonly resultats = computed(() => {
    const recherche = this.normaliser(this.recherche().trim());
    const adherents = this.adherents();
    return recherche ? adherents.filter(adherent =>
      this.normaliser(adherent.nom).includes(recherche)
      || this.normaliser(adherent.identifiant ?? '').includes(recherche)
    ) : adherents;
  });

  private normaliser(valeur: string): string {
    return valeur.normalize('NFD').replace(/\p{Diacritic}/gu, '').toLocaleLowerCase('fr');
  }
}
