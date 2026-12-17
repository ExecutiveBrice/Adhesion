import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { MaterielService } from './materiel.service';

describe('MaterielService — période d’emprunt', () => {
  it('transmet la photo à la création puis son retrait avec les autres informations', () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    const http = TestBed.inject(HttpTestingController);
    const service = TestBed.inject(MaterielService);
    const image = 'data:image/png;base64,cGhvdG8=';
    service.create('Objet', 1, false, 2, image).subscribe();
    const creation = http.expectOne(req => req.url.endsWith('/materiel'));
    expect(creation.request.body).toEqual({ nom: 'Objet', zonageId: 1, horsService: false, quantiteTotale: 2, image });
    creation.flush({});
    service.update(2, 'Objet renommé', 1, 2, '').subscribe();
    const modification = http.expectOne(req => req.url.endsWith('/materiel/2'));
    expect(modification.request.body).toEqual({ nom: 'Objet renommé', zonageId: 1, quantiteTotale: 2, image: '' });
    modification.flush({});
    http.verify();
  });

  it('envoie le même créneau pour la disponibilité et la création avec les quantités', () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    const http = TestBed.inject(HttpTestingController);
    const service = TestBed.inject(MaterielService);
    const debut = '2026-03-29T11:30';
    const fin = '2026-03-29T12:00';
    service.getDisponibilites(debut, fin).subscribe();
    const disponibilites = http.expectOne(req => req.url.endsWith('/materiel/disponibilites'));
    expect(disponibilites.request.params.get('debut')).toBe(debut);
    expect(disponibilites.request.params.get('fin')).toBe(fin);
    disponibilites.flush([]);
    const evenement = {
      nom: 'Projection', description: 'Séance publique', organisateurId: 7, debut, fin,
      materiels: [{ materielId: 2, quantite: 4 }]
    };
    service.creerEvenement(evenement).subscribe();
    const creation = http.expectOne(req => req.url.endsWith('/materiel/evenements'));
    expect(creation.request.method).toBe('POST');
    expect(creation.request.body).toEqual(evenement);
    creation.flush([]);
    http.verify();
  });
});
