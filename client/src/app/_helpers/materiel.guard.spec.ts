import { TestBed } from '@angular/core/testing';
import { ActivatedRouteSnapshot, provideRouter, Router, RouterStateSnapshot, UrlTree } from '@angular/router';
import { firstValueFrom, isObservable, of, throwError } from 'rxjs';
import { materielGuard } from './materiel.guard';
import { SectionManagementService } from '../_services/section-management.service';
import { TokenStorageService } from '../_services/token-storage.service';

describe('Accès à la page matériel', () => {
  let storage: jasmine.SpyObj<TokenStorageService>;
  let sections: jasmine.SpyObj<SectionManagementService>;
  beforeEach(() => {
    storage = jasmine.createSpyObj('TokenStorageService', ['getToken', 'getUser', 'isTokenExpired']);
    sections = jasmine.createSpyObj('SectionManagementService', ['sections']);
    storage.getToken.and.returnValue('token');
    storage.getUser.and.returnValue({ roles: [] });
    storage.isTokenExpired.and.returnValue(false);
    sections.sections.and.returnValue(of([]));
    TestBed.configureTestingModule({ providers: [
      provideRouter([]),
      { provide: TokenStorageService, useValue: storage },
      { provide: SectionManagementService, useValue: sections }
    ] });
  });
  const verifier = async () => {
    const result = TestBed.runInInjectionContext(() => materielGuard(
      {} as ActivatedRouteSnapshot, { url: '/materiel' } as RouterStateSnapshot
    ));
    return isObservable(result) ? firstValueFrom(result) : result;
  };

  it('redirige vers la connexion en l’absence de session', async () => {
    storage.getToken.and.returnValue(null);
    expect(TestBed.inject(Router).serializeUrl(await verifier() as UrlTree)).toBe('/login?returnUrl=%2Fmateriel');
  });

  it('redirige aussi un membre du CA si sa session est expirée', async () => {
    storage.getUser.and.returnValue({ roles: ['ROLE_MEMBRECA'] });
    storage.isTokenExpired.and.returnValue(true);
    expect(TestBed.inject(Router).serializeUrl(await verifier() as UrlTree)).toBe('/login?returnUrl=%2Fmateriel');
  });

  it('autorise un membre du CA sans vérifier ses affectations', async () => {
    storage.getUser.and.returnValue({ roles: ['ROLE_MEMBRECA'] });
    expect(await verifier()).toBeTrue();
    expect(sections.sections).not.toHaveBeenCalled();
  });

  it('autorise un gestionnaire dont le compte est affecté à une section', async () => {
    storage.getUser.and.returnValue({ roles: ['ROLE_USER'] });
    sections.sections.and.returnValue(of([{ id: 5, nom: 'Basket', couleur: '#000000' }]));
    expect(await verifier()).toBeTrue();
  });

  it('redirige vers le profil les comptes sans le rôle Membre du CA et sans affectation', async () => {
    for (const role of ['ROLE_USER', 'ROLE_BUREAU', 'ROLE_ADMIN', 'ROLE_LOGISTIQUE', 'ROLE_REFERENT']) {
      storage.getUser.and.returnValue({ roles: [role] });
      expect(TestBed.inject(Router).serializeUrl(await verifier() as UrlTree)).toBe('/profil');
    }
  });

  it('refuse l’accès lorsque la vérification des affectations échoue', async () => {
    sections.sections.and.returnValue(throwError(() => new Error('Sections indisponibles')));
    expect(TestBed.inject(Router).serializeUrl(await verifier() as UrlTree)).toBe('/profil');
  });
});
