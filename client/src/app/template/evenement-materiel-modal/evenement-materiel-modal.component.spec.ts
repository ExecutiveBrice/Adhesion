import { TestBed } from '@angular/core/testing';
import { NgbActiveModal } from '@ng-bootstrap/ng-bootstrap';
import { of } from 'rxjs';
import { MaterielService } from '../../_services/materiel.service';
import { ParamService } from '../../_services/param.service';
import { EvenementMaterielModalComponent } from './evenement-materiel-modal.component';

describe('Création d’un événement matériel', () => {
  let service: jasmine.SpyObj<MaterielService>;
  let modal: jasmine.SpyObj<NgbActiveModal>;

  beforeEach(() => {
    service = jasmine.createSpyObj<MaterielService>('MaterielService',
      ['getDisponibilites', 'creerEvenement', 'getOrganisateursEvenement']);
    service.getOrganisateursEvenement.and.returnValue(of([
      { id: 7, nom: 'Camille Martin' },
      { id: 8, nom: 'Élodie Dupont' }
    ]));
    modal = jasmine.createSpyObj<NgbActiveModal>('NgbActiveModal', ['close']);
    TestBed.configureTestingModule({
      imports: [EvenementMaterielModalComponent],
      providers: [
        { provide: MaterielService, useValue: service },
        { provide: NgbActiveModal, useValue: modal },
        { provide: ParamService, useValue: { getSalles: () => of([
          { id: 5, nom: 'Salle du parc', adresse: '42 rue du Parc', couleur: '#123456' }
        ]) } }
      ]
    });
  });

  it('signale une quantité en conflit et permet de créer l’événement avec cette quantité', async () => {
    const fixture = TestBed.createComponent(EvenementMaterielModalComponent);
    const component = fixture.componentInstance;
    const projecteur = { id: 2, nom: 'Projecteur', zonage: 'Réserve', quantiteDisponible: 0 };
    service.getDisponibilites.and.returnValue(of([projecteur]));
    service.creerEvenement.and.returnValue(of([]));
    component.nom = 'Projection';
    component.dateDebut = component.dateFin = '2027-01-19';
    component.heureDebut = '09:30';
    component.heureFin = '10:00';
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.nativeElement.querySelector('#evenement-organisateur').click();
    fixture.detectChanges();
    fixture.nativeElement.querySelector('[aria-labelledby="evenement-organisateur"] button').click();
    component.choisirMateriel();
    fixture.detectChanges();

    expect(service.getDisponibilites).toHaveBeenCalledWith('2027-01-19T09:30', '2027-01-19T10:00');
    expect(component.etapeMateriel).toBeTrue();
    const quantite: HTMLInputElement = fixture.nativeElement.querySelector('#evenement-materiel-2');
    quantite.value = '2';
    quantite.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    expect(component.selectionValide).toBeTrue();
    expect(fixture.nativeElement.querySelector('.alert-warning').textContent).toContain('Projecteur');
    expect(fixture.nativeElement.querySelector('fa-icon')).not.toBeNull();
    component.creerEvenement();
    expect(service.creerEvenement).toHaveBeenCalledWith({
      nom: 'Projection', description: '', organisateurId: 7, debut: '2027-01-19T09:30',
      fin: '2027-01-19T10:00', salleId: undefined, materiels: [{ materielId: 2, quantite: 2 }]
    });
    expect(modal.close).toHaveBeenCalledWith([]);
  });

  it('filtre les organisateurs par nom et réserve une salle sans matériel', async () => {
    service.getDisponibilites.and.returnValue(of([]));
    service.creerEvenement.and.returnValue(of([]));
    const fixture = TestBed.createComponent(EvenementMaterielModalComponent);
    const component = fixture.componentInstance;
    component.nom = 'Réunion';
    component.dateDebut = component.dateFin = '2027-01-19';
    fixture.detectChanges();
    await fixture.whenStable();

    const organisateur: HTMLButtonElement = fixture.nativeElement.querySelector('#evenement-organisateur');
    expect(component.informationsValides).toBeFalse();
    organisateur.click();
    fixture.detectChanges();
    const menu: HTMLElement = fixture.nativeElement.querySelector('[aria-labelledby="evenement-organisateur"]');
    const recherche = menu.querySelector('input')!;
    recherche.value = ' ELODIE ';
    recherche.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    const resultats = menu.querySelectorAll('button');
    expect(resultats.length).toBe(1);
    expect(resultats[0].textContent).toContain('Élodie Dupont');
    resultats[0].click();
    fixture.detectChanges();
    expect(organisateur.textContent).toContain('Élodie Dupont');
    expect(organisateur.getAttribute('aria-expanded')).toBe('false');

    const select: HTMLSelectElement = fixture.nativeElement.querySelector('#evenement-salle');
    expect(select.options[1].text).toContain('Salle du parc');
    select.selectedIndex = 1;
    select.dispatchEvent(new Event('change'));
    component.choisirMateriel();
    fixture.detectChanges();

    expect(fixture.nativeElement.textContent).toContain('Salle du parc');
    expect(component.selectionValide).toBeTrue();
    component.creerEvenement();
    expect(service.creerEvenement).toHaveBeenCalledWith(jasmine.objectContaining({ organisateurId: 8, salleId: 5, materiels: [] }));
    expect(modal.close).toHaveBeenCalledWith([]);
  });
});
