import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { environment } from 'src/environments/environment';
import { ApiRenderService } from '../../_services/api-render.service';
import { TokenStorageService } from '../../_services/token-storage.service';
import { AdherentsComponent } from './adherents.component';

describe('Filtre des adhérents par section', () => {
  for (const assignedIds of [[3], [3, 5]]) {
    it(`présélectionne ${assignedIds.length === 1 ? 'la section confiée' : 'les sections confiées'} puis permet de voir tous les adhérents`, async () => {
      TestBed.configureTestingModule({
        imports: [AdherentsComponent],
        providers: [
          provideRouter([]), provideHttpClient(), provideHttpClientTesting(),
          { provide: TokenStorageService, useValue: { getUser: () => ({ roles: ['ROLE_USER'] }) } }
        ]
      });
      const fixture = TestBed.createComponent(AdherentsComponent);
      const http = TestBed.inject(HttpTestingController);
      const sections = [{ id: 3, nom: 'Basket' }, { id: 4, nom: 'Danse' }, { id: 5, nom: 'Yoga' }];
      const listeUrl = `${environment.server}/adherent/managed/page`;
      const expectPage = (sectionIds: number[], content: object[] = []) => {
        const request = http.expectOne(req => req.url === listeUrl);
        expect(request.request.params.getAll('sectionIds') ?? []).toEqual(sectionIds.map(String));
        expect(request.request.params.get('page')).toBe('0');
        request.flush({ content, totalElements: content.length, totalPages: 1, number: 0 });
      };
      fixture.detectChanges();

      http.expectOne(`${environment.server}/section-management/sections`)
        .flush(sections.filter(section => assignedIds.includes(section.id)));
      http.expectOne(`${environment.server}/param/sections`).flush(sections);
      expectPage(assignedIds);
      TestBed.inject(ApiRenderService).notify();
      await fixture.whenStable();

      const select: HTMLSelectElement = fixture.nativeElement.querySelector('#adherent-section');
      expect(select.selectedOptions[0].textContent).toBe(assignedIds.length === 1 ? 'Basket' : 'Mes sections');
      const danse = Array.from(select.options).find(option => option.textContent === 'Danse')!;
      select.value = danse.value;
      select.dispatchEvent(new Event('change'));
      expectPage([4]);

      const reset: HTMLButtonElement = fixture.nativeElement.querySelector('.reset-button');
      reset.click();
      expectPage([], [{ id: 1, prenom: 'Camille', nom: 'Sans activité' }]);
      TestBed.inject(ApiRenderService).notify();
      await fixture.whenStable();
      expect(select.selectedOptions[0].textContent).toBe('Toutes les sections');
      expect(fixture.nativeElement.querySelector('.member-name strong').textContent.trim()).toBe('Sans activité Camille');
      http.verify();
    });
  }
});
