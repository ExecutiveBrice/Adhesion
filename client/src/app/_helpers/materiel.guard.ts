import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { TokenStorageService } from '../_services/token-storage.service';

export function peutCreerEvenementMateriel(roles: readonly string[]): boolean {
  return roles.some(role => ['ROLE_ADMIN', 'ROLE_MEMBRECA', 'ROLE_SECRETAIRE', 'ROLE_LOGISTIQUE', 'ROLE_REFERENT'].includes(role));
}

export const materielGuard: CanActivateFn = () => {
  const storage = inject(TokenStorageService);
  const router = inject(Router);
  if (!storage.getToken()) return router.createUrlTree(['/login']);
  const roles: string[] = storage.getUser().roles ?? [];
  return peutCreerEvenementMateriel(roles) || router.createUrlTree(['/inscription']);
};
