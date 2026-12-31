import { TestBed } from '@angular/core/testing';
import { ActivatedRouteSnapshot, CanActivateFn, Router, RouterStateSnapshot, provideRouter } from '@angular/router';
import { firstValueFrom, of } from 'rxjs';
import { SectionManagementService } from '../_services/section-management.service';
import { TokenStorageService } from '../_services/token-storage.service';
import { routes } from '../app.routes';
import { sectionListingAccessGuard } from './section-listing-access.guard';

describe('Accès aux pages de gestion par affectation de section', () => {
  let roles: string[];
  let expired: boolean;
  let sections: { id: number; nom: string; couleur: string }[];
  const check = (path: string) => {
    const route = routes.find(route => route.path === path)!;
    expect(route.canActivate).toContain(sectionListingAccessGuard);
    const guard = route.canActivate![0] as CanActivateFn;
    return TestBed.runInInjectionContext(() => guard(
      { data: route.data ?? {} } as ActivatedRouteSnapshot, { url: '/' + path } as RouterStateSnapshot
    ));
  };

  beforeEach(() => {
    roles = ['ROLE_ENCADRANT']; expired = false; sections = [];
    TestBed.configureTestingModule({ providers: [provideRouter([]), {
      provide: TokenStorageService,
      useValue: { getToken: () => 'jwt', isTokenExpired: () => expired, getUser: () => ({ roles }) }
    }, {
      provide: SectionManagementService, useValue: { sections: () => of(sections) }
    }] });
  });

  for (const path of ['activites', 'activites/nouvelle', 'activites/:activiteId', 'adherents', 'adhesions', 'pointage-sections']) {
    it(`exige une section confiée pour /${path}, quels que soient les rôles`, async () => {
      for (const role of ['ROLE_USER', 'ROLE_ADMIN', 'ROLE_ENCADRANT']) {
        roles = [role];
        const result = await firstValueFrom(check(path) as any);
        expect(TestBed.inject(Router).serializeUrl(result as any)).toBe('/profil');
      }

      sections = [{ id: 3, nom: 'Culture', couleur: '#000000' }];
      expect(await firstValueFrom(check(path) as any)).toBeTrue();
    });
  }

  it('renvoie un encadrant dont le jeton a expiré vers la connexion', () => {
    expired = true;
    expect(TestBed.inject(Router).serializeUrl(check('activites') as any)).toBe('/login?returnUrl=%2Factivites');
  });
});
