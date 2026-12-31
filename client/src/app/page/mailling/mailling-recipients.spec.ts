import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ActivatedRoute, provideRouter } from '@angular/router';
import { NgbConfig } from '@ng-bootstrap/ng-bootstrap';
import { environment } from 'src/environments/environment';
import { ToastService } from '../../_services/toast.service';
import { ApiRenderService } from '../../_services/api-render.service';
import { Email } from '../../models';
import { MaillingComponent } from './mailling.component';

describe('Mailing activity recipients by season', () => {
  let fixture: ComponentFixture<MaillingComponent>;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [MaillingComponent],
      providers: [
        provideRouter([]), provideHttpClient(), provideHttpClientTesting(),
        { provide: ToastService, useValue: jasmine.createSpyObj('ToastService', ['success', 'warning', 'error']) }
      ]
    });
    TestBed.inject(NgbConfig).animation = false;
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(MaillingComponent);
    fixture.detectChanges();
    http.expectOne(`${environment.server}/activite/catalogue`).flush([
      { id: 21, nom: 'Pilates', horaire: 'Mercredi' },
      { id: 22, nom: 'Pilates', horaire: 'Vendredi' }
    ]);
    http.expectOne(`${environment.server}/activite/allNm1`).flush([
      { id: 101, activiteId: 11, nom: 'Pilates', horaire: 'Mercredi' },
      { id: 102, activiteId: 12, nom: 'Pilates', horaire: 'Vendredi' }
    ]);
    http.expectOne(`${environment.server}/email/historique`).flush([]);
    fixture.componentInstance.subject = 'Information Pilates';
    fixture.componentInstance.content = 'Le prochain cours de Pilates.';
    TestBed.inject(ApiRenderService).notify();
    fixture.detectChanges();
  });

  afterEach(() => http.verify());

  for (const { season, nm1, ids } of [
    { season: '2026/2027', nm1: false, ids: [21, 22] },
    { season: '2025/2026', nm1: true, ids: [11, 12] }
  ]) {
    for (const selection of ['Pilates', 'Mercredi']) {
      it(`sends ${selection} from the ${season} season`, () => {
        const page: HTMLElement = fixture.nativeElement;
        const seasonButton = Array.from(page.querySelectorAll<HTMLButtonElement>('.recipients-panel button'))
          .find(button => button.textContent?.trim().endsWith(season));
        seasonButton!.click();
        fixture.detectChanges();
        const label = Array.from(page.querySelectorAll<HTMLLabelElement>('.recipients-panel label'))
          .find(candidate => candidate.textContent?.trim() === selection);
        label!.querySelector('input')!.click();
        fixture.detectChanges();
        page.querySelector<HTMLButtonElement>('.send-message')!.click();

        const request = http.expectOne({ method: 'POST', url: `${environment.server}/email/` });
        const email: Email = request.request.body;
        const selectedGroups = email.diffusion.filter(group => group.checked || group.horaires.some(slot => slot.checked));
        expect(selectedGroups.map(group => ({
          nom: group.nom,
          nm1: group.nm1,
          checked: group.checked,
          ids: group.horaires.filter(slot => slot.checked).map(slot => slot.id)
        }))).toEqual([{ nom: 'Pilates', nm1, checked: selection === 'Pilates', ids: selection === 'Pilates' ? ids : [ids[0]] }]);
        request.flush({});
      });
    }
  }
});

describe('Mailing des sections', () => {
  it('limite les destinataires à la section sélectionnée et envoie uniquement des identifiants d’activités', () => {
    TestBed.configureTestingModule({
      imports: [MaillingComponent],
      providers: [
        provideRouter([]), provideHttpClient(), provideHttpClientTesting(),
        { provide: ActivatedRoute, useValue: { snapshot: { data: { sectionMode: true } } } },
        { provide: ToastService, useValue: jasmine.createSpyObj('ToastService', ['success', 'warning', 'error']) }
      ]
    });
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(MaillingComponent);
    const component = fixture.componentInstance;
    const sectionsUrl = `${environment.server}/section-management/sections`;
    const mailUrl = `${environment.server}/email/sections`;
    fixture.detectChanges();

    http.expectOne(sectionsUrl).flush([{ id: 3, nom: 'Basket' }, { id: 4, nom: 'Danse' }]);
    http.expectOne(`${mailUrl}/3/activities`).flush([{ id: 15, nom: 'Basket loisirs' }]);
    http.expectOne(`${mailUrl}/3/historique`).flush([]);
    TestBed.inject(ApiRenderService).notify();
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('Basket loisirs');
    expect(fixture.nativeElement.textContent).not.toContain('Campagnes Brevo');
    component.selectActivity(15, true);

    component.selectSection(4);
    expect(component.selectedActivityIds.size).toBe(0);
    http.expectOne(`${mailUrl}/4/activities`).flush([{ id: 16, nom: 'Danse loisirs' }]);
    http.expectOne(`${mailUrl}/4/historique`).flush([]);
    TestBed.inject(ApiRenderService).notify();
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('Danse loisirs');
    expect(fixture.nativeElement.textContent).not.toContain('Basket loisirs');
    component.selectActivity(16, true);
    component.content = 'Prochaine séance de danse.';
    component.envoiMail('Information Danse');
    const request = http.expectOne({ method: 'POST', url: `${mailUrl}/4` });
    expect(request.request.body).toEqual({ activityIds: [16], subject: 'Information Danse', text: component.content });
    request.flush({ id: 1, nombre: 1, echecs: 0 });
    http.verify();
  });
});
