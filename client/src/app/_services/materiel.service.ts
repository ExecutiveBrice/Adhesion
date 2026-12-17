import { inject, Injectable } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { environment } from '../../environments/environment';
import { CreationEvenementMateriel, DisponibiliteMateriel, MembreCAMateriel, EmpruntCalendrierMateriel, EmpruntMateriel, Materiel, OrganisateurEvenement, Zonage } from '../models/materiel';

const API_URL = environment.server + '/materiel';

@Injectable({ providedIn: 'root' })
export class MaterielService {
  private readonly http = inject(HttpClient);

  getAll() { return this.http.get<Materiel[]>(API_URL); }
  getCalendrier(debut: string, fin: string) {
    return this.http.get<EmpruntCalendrierMateriel[]>(`${API_URL}/calendrier`, { params: { debut, fin } });
  }
  create(nom: string, zonageId: number, horsService = false, quantiteTotale = 1, image?: string) {
    return this.http.post<Materiel>(API_URL, { nom, zonageId, horsService, quantiteTotale, image });
  }
  update(id: number, nom: string, zonageId: number, quantiteTotale = 1, image?: string) {
    return this.http.put<Materiel>(`${API_URL}/${id}`, { nom, zonageId, quantiteTotale, image });
  }
  delete(id: number) { return this.http.delete<void>(`${API_URL}/${id}`); }
  getDisponibilites(debut: string, fin: string) {
    return this.http.get<DisponibiliteMateriel[]>(`${API_URL}/disponibilites`, { params: { debut, fin } });
  }
  creerEvenement(evenement: CreationEvenementMateriel) {
    return this.http.post<Materiel[]>(`${API_URL}/evenements`, evenement);
  }
  getOrganisateursEvenement() {
    return this.http.get<OrganisateurEvenement[]>(`${API_URL}/evenements/organisateurs`);
  }
  restituer(id: number, empruntId?: number, quantite?: number) { return this.http.post<Materiel>(`${API_URL}/${id}/retour`, { empruntId, quantite }); }
  commencerReservation(id: number, reservationId: number) {
    return this.http.post<Materiel>(`${API_URL}/${id}/reservations/${reservationId}/emprunt`, null);
  }
  annulerReservation(id: number, reservationId: number) {
    return this.http.delete<Materiel>(`${API_URL}/${id}/reservations/${reservationId}`);
  }
  getMembresCA() { return this.http.get<MembreCAMateriel[]>(`${API_URL}/membres-ca`); }
  getHistorique(id: number) { return this.http.get<EmpruntMateriel[]>(`${API_URL}/${id}/historique`); }
  updateHorsService(id: number, horsService: boolean, commentaire: string, quantiteHorsService?: number) {
    return this.http.patch<Materiel>(`${API_URL}/${id}/hors-service`, { horsService, commentaire, quantiteHorsService });
  }
  getZonages() { return this.http.get<Zonage[]>(`${API_URL}/zonages`); }
  createZonage(nom: string, couleur: string) {
    return this.http.post<Zonage>(`${API_URL}/zonages`, { nom, couleur });
  }
  updateZonage(zonage: Zonage) {
    return this.http.put<Zonage>(`${API_URL}/zonages/${zonage.id}`, zonage);
  }
  deleteZonage(id: number) { return this.http.delete<void>(`${API_URL}/zonages/${id}`); }
}
