import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpParams } from '@angular/common/http';
import { Observable } from 'rxjs';
import { environment } from 'src/environments/environment';
import { Accord, ActiviteLite, Adherent, AdherentLite, Document, ERole, Notification } from '../models';
import {AdherentFlat} from "../models/adherentFlat";
import {AdherentExport} from "../models/adherentExport";

const API_URL = environment.server+'/adherent/';

export interface AdherentPage {
  content: AdherentFlat[];
  totalElements: number;
  totalPages: number;
  number: number;
  size: number;
}

export interface AdherentUpdate {
  id: number | null;
  prenom: string;
  nom: string;
  genre: string;
  telephone: string;
  naissance: Date;
  lieuNaissance: string;
  adresse: string;
  codePostal: string;
  ville: string;
  mineur: boolean;
  adresseRepresentant: boolean;
  telephoneRepresentant: boolean;
  emailRepresentant: boolean;
  tribuId: string | null;
  representant: { id: number } | null;
  user: { username: string } | null;
  accords: Array<{
    id?: number;
    nom?: string;
    title?: string;
    text?: string;
    valide?: string;
    refus?: string;
    refusable?: boolean;
    etat: boolean;
    datePassage: Date | null;
  }>;
}

@Injectable({
  providedIn: 'root'
})
export class AdherentService {
  private http = inject(HttpClient);


  nouvelleAnnee(): Observable<any> {
    return this.http.post(API_URL + "nouvelleAnnee", null, {responseType: 'text'});
  }

  cleanNotification(): Observable<string> {
    return this.http.post(API_URL + 'cleanNotification', null, {responseType: 'text'});
  }

  cleanUserAlone(): Observable<string> {
    return this.http.delete(API_URL + 'cleanUserAlone', {responseType: 'text'});
  }

  envoyerRappels(): Observable<number> {
    return this.http.post<number>(API_URL + 'rappel', null);
  }

  deleteAdherent(adherentId : number): Observable<string> {
    let params = new HttpParams().set('adherentId', '' + adherentId + '');
    return this.http.delete(API_URL + 'deleteAdherent', {params, responseType: 'text' });
  }

  addAccord(adherentId: number, nomAccord: string): Observable<Accord[]> {
    let params = new HttpParams().set('adherentId', '' + adherentId + '').set('nomAccord', '' + nomAccord + '');
    return this.http.get<Accord[]>(API_URL+"addAccord", {params, responseType: 'json' });
  }

  removeAccord(adherentId: number, nomAccord: string): Observable<Accord[]> {
    let params = new HttpParams().set('adherentId', '' + adherentId + '').set('nomAccord', '' + nomAccord + '');
    return this.http.get<Accord[]>(API_URL+"removeAccord", {params, responseType: 'json' });
  }

  regenerate(adherentId: number): Observable<string> {
    let params = new HttpParams().set('adherentId', '' + adherentId + '');
    return this.http.post(API_URL + "regenerate", null, {params, responseType: 'text' });
  }


  addDocument(document:File, adherentId : number): Observable<Document> {
    let params = new HttpParams().set('adherentId', '' + adherentId + '');
    const formData: FormData = new FormData();

    formData.append('file', document);

    return this.http.post<Document>(API_URL + 'addDocument', formData, {params, responseType: 'json' });
  }

  deleteDoc(docId : number, adherentId : number): Observable<string> {
    let params = new HttpParams().set('docId', '' + docId + '').set('adherentId', '' + adherentId + '');
    return this.http.delete(API_URL + 'deleteDoc', {params, responseType: 'text' });
  }

  getAllId(): Observable<number[]> {
    return this.http.get<number[]>(API_URL + 'allId', { responseType: 'json' });
  }

  getAll(): Observable<Adherent[]> {
    return this.http.get<Adherent[]>(API_URL + 'all', { responseType: 'json' });
  }

  getAllLite(): Observable<AdherentFlat[]> {
    return this.http.get<AdherentFlat[]>(API_URL + 'allFlat', { responseType: 'json' });
  }

  getPage(page: number, size: number, search = '', activite = '', activiteNm1 = '',
          managed = false, sectionIds: number[] = []): Observable<AdherentPage> {
    const params = new HttpParams()
      .set('page', page)
      .set('size', size)
      .set('search', search)
      .set('activite', activite)
      .set('activiteNm1', activiteNm1)
      .set('sort', 'nom,asc')
      .append('sort', 'prenom,asc')
      .appendAll({ sectionIds });
    return this.http.get<AdherentPage>(API_URL + (managed ? 'managed/page' : 'page'), {params, responseType: 'json'});
  }

  getAllExportLite(): Observable<AdherentExport[]> {
    return this.http.get<AdherentExport[]>(API_URL + 'allExportLite', { responseType: 'json' });
  }


  getAllCours(): Observable<ActiviteLite[]> {
    return this.http.get<ActiviteLite[]>(API_URL + 'getAllCours', { responseType: 'json' });
  }

  getById(adherentId : number): Observable<Adherent> {
    let params = new HttpParams().set('adherentId', '' + adherentId + '');
    return this.http.get<Adherent>(API_URL + 'getById', {params, responseType: 'json' });
  }


  getEditableProfile(adherentId: number): Observable<Adherent> {
    return this.http.get<Adherent>(API_URL + 'managed/profile', { params: { adherentId } });
  }

  getByRole(role: ERole): Observable<AdherentLite[]> {
    let params = new HttpParams().set('role', role);
    return this.http.get<AdherentLite[]>(API_URL + 'getByRole', {params, responseType: 'json' });
  }


  updateEmail(email: string, adherentId : number): Observable<Adherent> {
    let params = new HttpParams().set('adherentId', '' + adherentId + '');
    return this.http.post<Adherent>(API_URL+"updateEmail", email, {params, responseType: 'json' });
  }

  addVisite(adherentId : number): Observable<Adherent> {
    let params = new HttpParams().set('adherentId', '' + adherentId + '');
    return this.http.post<Adherent>(API_URL+"addVisite", null,  {params, responseType: 'json' });
  }

  update(adherent: AdherentUpdate): Observable<Adherent> {
    return this.http.post<Adherent>(API_URL+"update", adherent, { responseType: 'json' });
  }

  changeTribu(referentId: number, adherentId: number): Observable<AdherentLite> {
    let params = new HttpParams().set('adherentId', '' + adherentId + '');
    return this.http.post<AdherentLite>(API_URL + 'changeTribu', referentId, {params, responseType: 'json' });
  }

  newAdherentDansTribu(tribuUuid: string): Observable<Adherent> {
    let params = new HttpParams().set('tribuUuid', '' + tribuUuid + '');
    return this.http.post<Adherent>(API_URL+"newAdherentDansTribu", null, {params, responseType: 'json' });
  }

}
