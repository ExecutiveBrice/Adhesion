import { ComponentFixture, TestBed } from '@angular/core/testing';
import { NgbModal, NgbModalConfig } from '@ng-bootstrap/ng-bootstrap';
import { of, Subject, throwError } from 'rxjs';
import { CalendrierMaterielComponent } from './calendrier-materiel.component';
import { MaterielService } from '../../_services/materiel.service';
import { EmpruntCalendrierMateriel, EvenementMateriel } from '../../models/materiel';

describe('Calendrier du matériel', () => {
  let fixture: ComponentFixture<CalendrierMaterielComponent>;
  let service: jasmine.SpyObj<MaterielService>;
  const evenement: EvenementMateriel = {
    id: 1, nom: 'Fête du quartier', organisateur: 'Camille Martin', description: 'Repas partagé',
    debut: '2026-12-31T14:00:00', fin: '2027-01-02T18:30:00'
  };
  const entree: EmpruntCalendrierMateriel = {
    materielId: 2, materielNom: 'Tables', zonage: { id: 1, nom: 'Réserve', couleur: '#123456' },
    emprunt: { id: 10, emprunteurId: 3, emprunteurNom: 'Camille Martin', quantite: 4, quantiteRetournee: 1,
      dateEmprunt: '2026-12-01T12:00:00Z', dateDebut: '2026-12-31', dateFinPrevue: '2027-01-02',
      dateRetour: null, enregistreParNom: null, rapporteParNom: null, evenement }
  };

  beforeEach(() => {
    jasmine.clock().install();
    jasmine.clock().mockDate(new Date(2026, 11, 15, 12));
    service = jasmine.createSpyObj('MaterielService', ['getCalendrier']);
    service.getCalendrier.and.returnValue(of([entree]));
    TestBed.configureTestingModule({
      imports: [CalendrierMaterielComponent],
      providers: [
        { provide: MaterielService, useValue: service },
        { provide: NgbModalConfig, useFactory: () => Object.assign(new NgbModalConfig(), { animation: false }) }
      ]
    });
  });

  afterEach(() => {
    TestBed.inject(NgbModal).dismissAll();
    fixture?.destroy();
    jasmine.clock().uninstall();
  });

  function afficher() {
    fixture = TestBed.createComponent(CalendrierMaterielComponent);
    fixture.detectChanges();
    return fixture.componentInstance;
  }

  function jour(iso: string) {
    return fixture.nativeElement.querySelector(`[data-date="${iso}"]`) as HTMLElement;
  }

  function boutonsEvenement(iso: string) {
    return jour(iso).querySelectorAll<HTMLButtonElement>('.jour-evenement');
  }

  it('affiche le mois courant et le suivant, du lundi au dimanche, en passant à l’année suivante', () => {
    afficher();
    expect(service.getCalendrier).toHaveBeenCalledOnceWith('2026-12-01', '2027-01-31');
    const mois = fixture.nativeElement.querySelectorAll('.mois');
    expect(mois.length).toBe(2);
    expect(mois[0].querySelector('h2').textContent).toBe('décembre 2026');
    expect(mois[1].querySelector('h2').textContent).toBe('janvier 2027');
    expect(mois[0].querySelector('.jours-mois').children[0].classList).toContain('jour-vide');
    expect(mois[0].querySelector('.jours-mois').children[1].dataset.date).toBe('2026-12-01');
    expect(jour('2026-12-15').querySelector('[aria-current="date"]')).not.toBeNull();
  });

  it('navigue de mois en mois et conserve la période lors d’une actualisation du matériel', () => {
    afficher();
    const suivant = fixture.nativeElement.querySelector('[aria-label="Mois suivant"]') as HTMLButtonElement;
    const precedent = fixture.nativeElement.querySelector('[aria-label="Mois précédent"]') as HTMLButtonElement;
    suivant.click(); fixture.detectChanges();
    expect(service.getCalendrier).toHaveBeenCalledWith('2027-01-01', '2027-02-28');
    expect(boutonsEvenement('2027-01-01')[0].textContent).toContain(evenement.nom);

    fixture.componentRef.setInput('materiels', []); fixture.detectChanges();
    expect(service.getCalendrier).toHaveBeenCalledTimes(3);
    expect(fixture.nativeElement.querySelector('.calendrier-navigation h2').textContent).toBe('janvier 2027');

    precedent.click(); fixture.detectChanges();
    precedent.click(); fixture.detectChanges();
    expect(service.getCalendrier).toHaveBeenCalledWith('2026-11-01', '2026-12-31');
    expect(fixture.nativeElement.querySelector('.calendrier-navigation h2').textContent).toBe('novembre 2026');
  });

  it('affiche chaque événement une fois par jour et ouvre ses détails et tous ses matériels au clic', () => {
    const chaises = { ...entree, materielId: 5, materielNom: 'Chaises',
      emprunt: { ...entree.emprunt, id: 11, quantite: 16, quantiteRetournee: 16, dateRetour: '2026-12-31T19:00:00Z' } };
    const empruntSeul = { ...entree, materielNom: 'Barnum',
      emprunt: { ...entree.emprunt, id: 12, evenement: null } };
    service.getCalendrier.and.returnValue(of([entree, chaises, empruntSeul]));
    afficher();
    expect(boutonsEvenement('2026-12-30').length).toBe(0);
    for (const iso of ['2026-12-31', '2027-01-01', '2027-01-02']) {
      const boutons = boutonsEvenement(iso);
      expect(boutons.length).toBe(1);
      expect(boutons[0].textContent).toContain(evenement.nom);
      expect(jour(iso).textContent).not.toContain('Tables');
    }
    expect(boutonsEvenement('2027-01-03').length).toBe(0);

    boutonsEvenement('2027-01-01')[0].click();
    fixture.detectChanges();
    const modale = document.querySelector('ngb-modal-window')!;
    expect(modale.querySelector('.modal-title')!.textContent).toBe(evenement.nom);
    for (const libelle of [evenement.organisateur, evenement.description, '31/12/2026 14:00',
      '02/01/2027 18:30', 'Chaises × 16', 'Tables × 4', '3 restant(s) à rendre']) {
      expect(modale.textContent).toContain(libelle);
    }
    expect(modale.textContent).not.toContain('Barnum');
  });

  it('rend tous les événements d’une journée directement cliquables', () => {
    service.getCalendrier.and.returnValue(of([entree, ...[2, 3].map(id => ({
      ...entree, emprunt: { ...entree.emprunt, id: 10 + id, evenement: { ...evenement, id, nom: `Événement ${id}` } }
    }))]));
    afficher();
    expect(boutonsEvenement('2027-01-01').length).toBe(3);
  });

  it('garde la navigation et la relance utilisables après une erreur', () => {
    service.getCalendrier.and.returnValue(new Subject<EmpruntCalendrierMateriel[]>());
    afficher();
    const suivant = fixture.nativeElement.querySelector('[aria-label="Mois suivant"]') as HTMLButtonElement;
    service.getCalendrier.and.returnValue(throwError(() => new Error('réseau')));
    suivant.click(); fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('[role="alert"]').textContent).toContain('n’a pas pu être chargé');
    expect(fixture.nativeElement.querySelector('[aria-label="Mois suivant"]')).toBe(suivant);
    service.getCalendrier.and.returnValue(of([entree]));
    fixture.nativeElement.querySelector('.alert button').click(); fixture.detectChanges();
    expect(boutonsEvenement('2027-01-01').length).toBe(1);
  });

  it('annule la requête précédente lorsqu’une nouvelle actualisation commence', () => {
    const ancienne = new Subject<EmpruntCalendrierMateriel[]>();
    service.getCalendrier.and.returnValue(ancienne);
    const component = afficher();
    service.getCalendrier.and.returnValue(of([entree]));
    component.charger();
    ancienne.next([]); fixture.detectChanges();
    expect(boutonsEvenement('2026-12-31').length).toBe(1);
  });

  it('préserve les journées autour du changement d’heure et exclut le lendemain si l’événement finit à minuit', () => {
    jasmine.clock().mockDate(new Date(2028, 1, 29, 12));
    service.getCalendrier.and.returnValue(of([{ ...entree, emprunt: { ...entree.emprunt,
      evenement: { ...evenement, debut: '2028-03-25T10:00:00', fin: '2028-03-27T00:00:00' }
    } }]));
    afficher();
    expect(service.getCalendrier).toHaveBeenCalledOnceWith('2028-02-01', '2028-03-31');
    expect(jour('2028-02-29')).not.toBeNull();
    expect(boutonsEvenement('2028-03-25').length).toBe(1);
    expect(boutonsEvenement('2028-03-26').length).toBe(1);
    expect(boutonsEvenement('2028-03-27').length).toBe(0);
  });
});
