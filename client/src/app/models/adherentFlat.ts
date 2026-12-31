import { ERole } from './eRole';

export class AdherentFlat {
  id!: number;
  prenom!: string;
  nom!: string;
  nomPrenom!: string;

  adresse!: string;
  email!: string;
  telephone!: string;

  activitesNm1!: string;
  accords!: string;
  adhesions!: string
  lieuNaissance!: string;
  naissance!: string;
  tribuId!: string | null;
  roles!: ERole[];
  referentSection!: boolean;
  referentActivite!: boolean;

}
