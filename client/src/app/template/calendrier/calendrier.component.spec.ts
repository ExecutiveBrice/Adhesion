import { registerLocaleData } from '@angular/common';
import localeFr from '@angular/common/locales/fr';
import { TestBed } from '@angular/core/testing';
import { of } from 'rxjs';
import { ActiviteService } from '../../_services/activite.service';
import { ParamService } from '../../_services/param.service';
import { CalendrierComponent } from './calendrier.component';

describe('Réservations de salles dans le calendrier général', () => {
  it('affiche la salle sur les jours occupés par un événement commencé la semaine précédente', () => {
    registerLocaleData(localeFr);
    const activites = jasmine.createSpyObj<ActiviteService>('ActiviteService', ['getCalendrier', 'getReservationsSalle']);
    activites.getCalendrier.and.returnValue(of([]));
    activites.getReservationsSalle.and.returnValue(of([{
      id: 1, titre: 'Réunion', lieu: 'Salle du parc', adresseSalle: '42 rue du Parc', couleurSalle: '#123456',
      debut: '2027-01-17T19:30:00', fin: '2027-01-20T00:00:00'
    }]));
    TestBed.configureTestingModule({
      imports: [CalendrierComponent],
      providers: [
        { provide: ActiviteService, useValue: activites },
        { provide: ParamService, useValue: { getAgendasGoogle: () => of([]) } }
      ]
    });
    const fixture = TestBed.createComponent(CalendrierComponent);
    const calendrier = fixture.componentInstance;
    calendrier.dateAffichee = new Date(2027, 0, 19);
    fixture.detectChanges();

    expect(activites.getReservationsSalle).toHaveBeenCalledWith('2027-01-18', '2027-01-24');
    expect(calendrier.calendrier.filter(jour => jour.evenements.length).map(jour => jour.iso))
      .toEqual(['2027-01-18', '2027-01-19']);
    fixture.nativeElement.querySelectorAll('[role="gridcell"]')[1].click();
    fixture.detectChanges();
    const detail = fixture.nativeElement.querySelector('.detail-seance').textContent;
    expect(detail).toContain('Réunion');
    expect(detail).toContain('Salle du parc');
    expect(detail).toContain('Salle réservée');
  });
});
