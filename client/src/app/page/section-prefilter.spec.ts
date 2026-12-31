import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { environment } from 'src/environments/environment';
import { ApiRenderService } from '../_services/api-render.service';
import { TokenStorageService } from '../_services/token-storage.service';
import { ActivitesComponent } from './activites/activites.component';
import { AdhesionsComponent } from './adhesions/adhesions.component';

describe('Filtre des sections sur les pages Activités et Adhésions', () => {
  const sections = [{ id: 3, nom: 'Basket' }, { id: 5, nom: 'Yoga' }];
  const emptyPage = { content: [], totalElements: 0, totalPages: 0, number: 0 };

  it('affiche les commandes uniquement pour les adhésions de la section gérée', async () => {
    TestBed.configureTestingModule({
      imports: [AdhesionsComponent],
      providers: [
        provideRouter([]), provideHttpClient(), provideHttpClientTesting(),
        { provide: TokenStorageService, useValue: { getUser: () => ({ id: 1, roles: ['ROLE_USER'] }) } }
      ]
    });
    const fixture = TestBed.createComponent(AdhesionsComponent);
    const http = TestBed.inject(HttpTestingController);
    fixture.detectChanges();

    http.expectOne(`${environment.server}/section-management/sections`).flush([sections[0]]);
    const memberships = sections.map((section, index) => ({
      id: 21 + index, activite: { id: index + 1, nom: section.nom, section },
      adherent: { id: 11 + index, nom: 'Martin', prenom: 'Camille' },
      paiements: [], accords: [], statutActuel: 'Validée', flag: false
    }));
    http.expectOne(req => req.url === `${environment.server}/adhesion/managed/page`).flush({
      ...emptyPage, content: memberships, totalElements: 2, totalPages: 1
    });
    TestBed.inject(ApiRenderService).notify();
    fixture.detectChanges();

    const rows = fixture.nativeElement.querySelectorAll('tbody tr');
    const editable = rows[0].querySelector('button[title="Signaler cette adhésion"]') as HTMLButtonElement;
    expect(editable).not.toBeNull();
    expect(rows[1].querySelector('.status-cell select, .note-cell textarea, button[title="Signaler cette adhésion"]')).toBeNull();
    editable.click();
    const request = http.expectOne(req => req.url === `${environment.server}/adhesion/updateFlag`);
    expect(request.request.params.get('adhesionId')).toBe('21');
    expect(request.request.params.get('statut')).toBe('true');
    request.flush({ ...memberships[0], flag: true });
    TestBed.inject(ApiRenderService).notify();
    fixture.detectChanges();
    await fixture.whenStable();
    expect(rows[0].querySelector('button[title="Retirer le signalement"]')).not.toBeNull();
    http.verify();
  });

  for (const { component, endpoint, label, name } of [
    { component: ActivitesComponent, endpoint: 'activite', label: '#activite-section', name: 'Activités' },
    { component: AdhesionsComponent, endpoint: 'adhesion', label: '#section-filter-button', name: 'Adhésions' }
  ]) {
    for (const admin of [false, true]) {
      it(`présélectionne les sections dans ${name} pour ${admin ? 'un administrateur affecté' : 'un gestionnaire'}`, async () => {
        TestBed.configureTestingModule({
          imports: [component],
          providers: [
            provideRouter([]), provideHttpClient(), provideHttpClientTesting(),
            { provide: TokenStorageService, useValue: { getUser: () => ({ roles: [admin ? 'ROLE_ADMIN' : 'ROLE_USER'] }) } }
          ]
        });
        const fixture = TestBed.createComponent<object>(component);
        const http = TestBed.inject(HttpTestingController);
        const url = `${environment.server}/${endpoint}/${admin ? '' : 'managed/'}page`;
        const expectPage = (sectionIds: string[]) => {
          const request = http.expectOne(req => req.url === url);
          expect(request.request.params.getAll('sectionIds') ?? []).toEqual(sectionIds);
          expect(request.request.params.get('page')).toBe('0');
          request.flush(emptyPage);
        };
        fixture.detectChanges();

        if (admin && endpoint === 'activite') {
          http.expectOne(`${environment.server}/param/sections`).flush(sections);
        }
        if (admin && endpoint === 'adhesion') {
          http.expectOne(`${environment.server}/activite/catalogue`).flush([]);
          http.expectOne(`${environment.server}/adhesion/statuses`).flush([]);
        }
        http.expectNone(req => req.url === url);
        http.expectOne(`${environment.server}/section-management/sections`).flush(admin ? sections : [sections[0]]);
        expectPage(admin ? ['3', '5'] : ['3']);
        TestBed.inject(ApiRenderService).notify();
        await fixture.whenStable();

        const control: HTMLSelectElement | HTMLButtonElement = fixture.nativeElement.querySelector(label);
        const selection = control instanceof HTMLSelectElement ? control.selectedOptions[0] : control;
        expect(selection.textContent?.trim()).toBe(admin ? 'Mes sections' : 'Basket');

        const reset: HTMLButtonElement = fixture.nativeElement.querySelector('.reset-button');
        expect(reset.disabled).toBeFalse();
        reset.click();
        expectPage([]);
        http.verify();
      });
    }
  }
});
