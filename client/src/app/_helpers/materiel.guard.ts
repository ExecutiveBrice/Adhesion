import { inject } from '@angular/core';
import { CanActivateFn } from '@angular/router';
import { TokenStorageService } from '../_services/token-storage.service';
import { sectionListingAccessGuard } from './section-listing-access.guard';

export function peutCreerEvenementMateriel(roles: readonly string[]): boolean {
  return roles.some(role => ['ROLE_ADMIN', 'ROLE_MEMBRECA', 'ROLE_LOGISTIQUE', 'ROLE_REFERENT'].includes(role));
}

export const materielGuard: CanActivateFn = (route, state) => {
  const storage = inject(TokenStorageService);
  if (storage.getToken() && !storage.isTokenExpired() && storage.getUser().roles?.includes('ROLE_MEMBRECA')) {
    return true;
  }
  return sectionListingAccessGuard(route, state);
};
