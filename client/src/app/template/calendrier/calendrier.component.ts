import { Component, DestroyRef, Input, OnChanges, OnInit, SimpleChanges, inject } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { catchError, forkJoin, of, Subscription } from 'rxjs';
import { ActiviteService } from 'src/app/_services/activite.service';
import { ParamService } from 'src/app/_services/param.service';
import { AgendaGoogleConfiguration } from 'src/app/models';
import { EvenementGoogleAgenda, ReservationSalleCalendrier, SeanceCalendrier } from 'src/app/models/seance';
import { faCalendarPlus, faCheck, faChevronLeft, faChevronRight, faFileArrowDown, faTriangleExclamation, faXmark } from '@fortawesome/free-solid-svg-icons';
import { NgClass, DatePipe } from '@angular/common';
import { FaIconComponent } from '@fortawesome/angular-fontawesome';
import { registerApiViewRefresh } from 'src/app/_services/api-render.service';

interface EvenementCalendrier {
  id: string;
  titre: string;
  lieu: string | null;
  adresseSalle?: string | null;
  commentaire?: string | null;
  debut: string;
  fin: string;
  source: 'SEANCE' | 'GOOGLE' | 'RESERVATION_SALLE';
  journeeEntiere: boolean;
  agenda?: string;
  agendaSource?: string;
  couleurSalle?: string | null;
  lien?: string | null;
  etatSeance?: SeanceCalendrier['etatSeance'];
}

interface JourCalendrier {
  date: Date;
  iso: string;
  numero: number;
  dansLeMois: boolean;
  aujourdhui: boolean;
  evenements: EvenementCalendrier[];
}

@Component({
    selector: 'app-calendrier',
    templateUrl: './calendrier.component.html',
    styleUrls: ['../../page/login/login.component.css'],
    imports: [NgClass, FaIconComponent, DatePipe]
})
export class CalendrierComponent implements OnInit, OnChanges {
  private readonly apiViewRefresh = registerApiViewRefresh();
  private paramService = inject(ParamService);
  private activiteService = inject(ActiviteService);
  private readonly destroyRef = inject(DestroyRef);
  private chargementEnCours?: Subscription;

  @Input() tribuUuid?: string;

  calendrier: JourCalendrier[] = [];
  jourSelectionne: JourCalendrier | null = null;
  popupJourOuverte = false;
  chargementCalendrier = false;
  erreurCalendrier = '';
  erreurReservationsSalle = '';
  agendasGoogle: AgendaGoogleConfiguration[] = [];
  googleAgendaIds: string[] = [];
  googleAgendaErreur = '';
  exportCalendrierEnCours = false;
  erreurExportCalendrier = '';
  dateAffichee = this.aujourdhui();
  readonly joursSemaine = ['Lun', 'Mar', 'Mer', 'Jeu', 'Ven', 'Sam', 'Dim'];
  faXmark = faXmark;
  faCheck = faCheck;
  faTriangleExclamation = faTriangleExclamation;
  faChevronLeft = faChevronLeft;
  faChevronRight = faChevronRight;
  faCalendarPlus = faCalendarPlus;
  faFileArrowDown = faFileArrowDown;

  ngOnInit(): void { this.chargerConfigurationAgendas(); }

  ngOnChanges(changes: SimpleChanges): void {
    if (changes['tribuUuid'] && !changes['tribuUuid'].firstChange && this.agendasGoogle) this.chargerCalendrier();
  }

  chargerConfigurationAgendas(): void {
    this.paramService.getAgendasGoogle().subscribe({
      next: agendas => {
        this.agendasGoogle = agendas.filter(agenda => agenda.isVisisbleApp);
        this.googleAgendaIds = this.agendasGoogle.map(agenda => agenda.source);
        this.chargerCalendrier();
      },
      error: () => {
        this.agendasGoogle = [];
        this.googleAgendaIds = [];
        this.googleAgendaErreur = "La configuration des agendas Google n'est pas disponible pour le moment.";
        this.chargerCalendrier();
      }
    });
  }

  get libelleSemaine(): string {
    const debut = this.premierJourSemaineCourante();
    const fin = new Date(debut);
    fin.setDate(fin.getDate() + 6);
    const format = new Intl.DateTimeFormat('fr-FR', { day: 'numeric', month: 'long', year: 'numeric' });
    return `Semaine du ${format.format(debut)} au ${format.format(fin)}`;
  }
  get libelleAujourdhui(): string {
    return new Intl.DateTimeFormat('fr-FR', { weekday: 'long', day: 'numeric', month: 'long', year: 'numeric' }).format(this.dateAffichee);
  }
  get libelleJourSelectionne(): string {
    return this.jourSelectionne ? new Intl.DateTimeFormat('fr-FR', { weekday: 'long', day: 'numeric', month: 'long', year: 'numeric' }).format(this.jourSelectionne.date) : '';
  }
  selectionnerJour(jour: JourCalendrier): void { this.jourSelectionne = jour; this.popupJourOuverte = true; }
  fermerPopupJour(): void { this.popupJourOuverte = false; }

  changerPeriode(nombreDeJours: number): void {
    const nouvelleDate = new Date(this.dateAffichee);
    nouvelleDate.setDate(nouvelleDate.getDate() + nombreDeJours);
    this.dateAffichee = nouvelleDate;
    this.popupJourOuverte = false;
    this.chargerCalendrier();
  }

  chargerCalendrier(): void {
    this.chargementEnCours?.unsubscribe();
    const debut = this.premierJourSemaineCourante();
    const fin = new Date(debut); fin.setDate(fin.getDate() + 6);
    this.chargementCalendrier = true; this.erreurCalendrier = ''; this.googleAgendaErreur = '';
    this.erreurReservationsSalle = '';
    const dateDebut = this.dateIso(debut); const dateFin = this.dateIso(fin);
    const seances$ = this.activiteService.getCalendrier(dateDebut, dateFin, this.tribuUuid).pipe(catchError(() => {
      this.erreurCalendrier = "Le calendrier des séances n'est pas disponible pour le moment.";
      return of([] as SeanceCalendrier[]);
    }));
    const google$ = this.googleAgendaIds.length ? this.activiteService.getCalendrierGoogle(dateDebut, dateFin, this.googleAgendaIds).pipe(catchError(() => {
      this.googleAgendaErreur = "Les agendas Google publics ne sont pas disponibles pour le moment.";
      return of({ evenements: [] as EvenementGoogleAgenda[], erreurs: [] });
    })) : of({ evenements: [] as EvenementGoogleAgenda[], erreurs: [] });
    const reservations$ = this.tribuUuid ? of([] as ReservationSalleCalendrier[])
      : this.activiteService.getReservationsSalle(dateDebut, dateFin).pipe(catchError(() => {
        this.erreurReservationsSalle = 'Les réservations de salles sont temporairement indisponibles.';
        return of([] as ReservationSalleCalendrier[]);
      }));
    this.chargementEnCours = forkJoin({ seances: seances$, google: google$, reservations: reservations$ })
      .pipe(takeUntilDestroyed(this.destroyRef)).subscribe(({ seances, google, reservations }) => {
        this.googleAgendaErreur ||= google.erreurs.join(' ');
        this.construireCalendrier(debut, seances, google.evenements, reservations);
        this.chargementCalendrier = false;
      });
  }

  heure(dateHeure: string): string { return dateHeure?.substring(11, 16) || ''; }
  etatLibelle(etat?: SeanceCalendrier['etatSeance']): string { return etat === 'ANNULEE' ? 'Annulée' : etat === 'REALISEE' ? 'Réalisée' : etat === 'MODIFIEE' ? 'Modifiée' : 'Programmée'; }
  iconeEtat(etat?: SeanceCalendrier['etatSeance']) { return etat === 'ANNULEE' ? this.faXmark : etat === 'REALISEE' ? this.faCheck : this.faTriangleExclamation; }
  classeEtat(etat?: SeanceCalendrier['etatSeance']): string { return `etat-${(etat || 'PROGRAMMEE').toLowerCase()}`; }
  heureEvenement(evenement: EvenementCalendrier): string { return evenement.journeeEntiere ? 'Journée' : this.heure(evenement.debut); }
  classeEvenement(evenement: EvenementCalendrier): string { return evenement.source === 'GOOGLE' ? 'source-google' : this.classeEtat(evenement.etatSeance); }
  couleurEvenement(evenement: EvenementCalendrier): string { return evenement.source === 'GOOGLE' ? this.agendasGoogle.find(a => a.source === evenement.agendaSource)?.couleur || '#D29438' : evenement.couleurSalle || '#5CBBaf'; }
  nomAgenda(evenement: EvenementCalendrier): string { return this.agendasGoogle.find(a => a.source === evenement.agendaSource)?.nom || evenement.agenda || 'Agenda Google'; }
  sourceEvenement(evenement: EvenementCalendrier): string {
    if (evenement.source === 'RESERVATION_SALLE') return 'Salle réservée';
    return evenement.source === 'GOOGLE' ? `Google · ${this.nomAgenda(evenement)}` : this.etatLibelle(evenement.etatSeance);
  }
  lienActivite(evenement: EvenementCalendrier): string | null { return evenement.source === 'SEANCE' ? this.lienUrl(evenement.lien) : null; }
  lienAdresseSalle(evenement: EvenementCalendrier): string | null { return evenement.adresseSalle?.trim() ? `https://www.google.com/maps/search/?api=1&query=${encodeURIComponent(evenement.adresseSalle.trim())}` : null; }

  telechargerSeancesGoogle(): void {
    const debut = this.aujourdhui();
    const fin = new Date(debut);
    fin.setFullYear(fin.getFullYear() + 1);
    this.exportCalendrierEnCours = true;
    this.erreurExportCalendrier = '';

    this.activiteService.getCalendrier(this.dateIso(debut), this.dateIso(fin), this.tribuUuid).subscribe({
      next: seances => {
        const contenu = this.creerFichierIcs(seances.filter(seance => seance.etatSeance !== 'ANNULEE'));
        const fichier = new Blob([contenu], { type: 'text/calendar;charset=utf-8' });
        const lien = URL.createObjectURL(fichier);
        const telechargement = document.createElement('a');
        telechargement.href = lien;
        telechargement.download = 'seances.ics';
        telechargement.click();
        URL.revokeObjectURL(lien);
        this.exportCalendrierEnCours = false;
      },
      error: () => {
        this.erreurExportCalendrier = "Impossible de préparer le fichier d'import Google Agenda pour le moment.";
        this.exportCalendrierEnCours = false;
      }
    });
  }

  lienGoogleAgenda(evenement: EvenementCalendrier): string | null {
    if (evenement.source !== 'SEANCE' || evenement.etatSeance === 'ANNULEE') {
      return null;
    }

    const description = [
      this.texteCalendrier(evenement.commentaire),
      this.lienActivite(evenement)
    ].filter(Boolean).join('\n\n');
    const lieu = evenement.adresseSalle?.trim() || evenement.lieu?.trim() || '';
    const params = new URLSearchParams({
      action: 'TEMPLATE',
      text: evenement.titre,
      dates: `${this.dateGoogleAgenda(evenement.debut)}/${this.dateGoogleAgenda(evenement.fin)}`,
      ctz: 'Europe/Paris'
    });
    if (description) params.set('details', description);
    if (lieu) params.set('location', lieu);

    return `https://calendar.google.com/calendar/render?${params.toString()}`;
  }

  private dateGoogleAgenda(dateHeure: string): string {
    return dateHeure.replace(/[-:]/g, '').replace(/\.\d+/, '');
  }

  private texteCalendrier(texte?: string | null): string {
    return (texte || '')
      .replace(/<[^>]*>/g, ' ')
      .replace(/&nbsp;/gi, ' ')
      .replace(/&amp;/gi, '&')
      .replace(/&lt;/gi, '<')
      .replace(/&gt;/gi, '>')
      .replace(/&quot;/gi, '"')
      .replace(/&#39;/gi, "'")
      .replace(/\s+/g, ' ')
      .trim();
  }

  private lienUrl(lien?: string | null): string | null {
    if (!lien?.trim()) return null;
    const lienNettoye = lien.trim();
    return /^https?:\/\//i.test(lienNettoye) ? lienNettoye : `https://${lienNettoye}`;
  }

  private creerFichierIcs(seances: SeanceCalendrier[]): string {
    const maintenant = new Date().toISOString()
      .replace(/\.\d{3}Z$/, 'Z')
      .replace(/[-:]/g, '');
    const evenements = seances.map(seance => {
      const description = [
        this.texteCalendrier(seance.commentaire),
        this.lienUrl(seance.lien)
      ].filter(Boolean).join('\\n\\n');
      return [
        'BEGIN:VEVENT',
        `UID:seance-${seance.id}@adhesion`,
        `DTSTAMP:${maintenant}`,
        `DTSTART;TZID=Europe/Paris:${this.dateGoogleAgenda(seance.debut)}`,
        `DTEND;TZID=Europe/Paris:${this.dateGoogleAgenda(seance.fin)}`,
        `SUMMARY:${this.echapperIcs(seance.activiteNom)}`,
        description ? `DESCRIPTION:${this.echapperIcs(description)}` : '',
        seance.adresseSalle || seance.salle ? `LOCATION:${this.echapperIcs(seance.adresseSalle || seance.salle)}` : '',
        'END:VEVENT'
      ].filter(Boolean).join('\r\n');
    });
    return [
      'BEGIN:VCALENDAR',
      'VERSION:2.0',
      'PRODID:-//Adhesion//Séances//FR',
      'CALSCALE:GREGORIAN',
      'X-WR-CALNAME:Séances',
      'X-WR-TIMEZONE:Europe/Paris',
      ...evenements,
      'END:VCALENDAR',
      ''
    ].join('\r\n');
  }

  private echapperIcs(valeur: string): string {
    return valeur
      .replace(/\\/g, '\\\\')
      .replace(/\r?\n/g, '\\n')
      .replace(/;/g, '\\;')
      .replace(/,/g, '\\,');
  }

  private premierJourSemaineCourante(): Date {
    const debut = new Date(this.dateAffichee);
    debut.setHours(0, 0, 0, 0);
    debut.setDate(debut.getDate() - (debut.getDay() + 6) % 7);
    return debut;
  }
  private construireCalendrier(debut: Date, seances: SeanceCalendrier[], google: EvenementGoogleAgenda[],
      reservations: ReservationSalleCalendrier[]): void {
    const parJour = new Map<string, EvenementCalendrier[]>();
    const evenements: EvenementCalendrier[] = [
      ...seances.map(s => ({ id: `seance-${s.id}`, titre: s.activiteNom, lieu: s.salle, adresseSalle: s.adresseSalle, commentaire: s.commentaire, couleurSalle: s.couleurSalle, lien: s.lien, debut: s.debut, fin: s.fin, source: 'SEANCE' as const, journeeEntiere: false, etatSeance: s.etatSeance })),
      ...google.map(e => ({ ...e, source: 'GOOGLE' as const })),
      ...reservations.map(r => ({ ...r, id: `reservation-salle-${r.id}`, source: 'RESERVATION_SALLE' as const, journeeEntiere: false }))
    ];
    const fin = new Date(debut);
    fin.setDate(fin.getDate() + 7);
    evenements.forEach(e => {
      const premier = new Date(`${e.debut.substring(0, 10)}T12:00:00`);
      const dernier = new Date(`${e.fin.substring(0, 10)}T12:00:00`);
      if (e.journeeEntiere || (e.source === 'RESERVATION_SALLE' && this.heure(e.fin) === '00:00')) {
        dernier.setDate(dernier.getDate() - 1);
      }
      const date = new Date(Math.max(+debut, +premier));
      for (; date <= dernier && date < fin; date.setDate(date.getDate() + 1)) {
        const iso = this.dateIso(date);
        parJour.set(iso, [...(parJour.get(iso) || []), e]);
      }
    });
    const aujourdHui = this.dateIso(new Date());
    this.calendrier = Array.from({ length: 7 }, (_, index) => {
      const date = new Date(debut); date.setDate(debut.getDate() + index); const iso = this.dateIso(date);
      return { date, iso, numero: date.getDate(), dansLeMois: true, aujourdhui: iso === aujourdHui, evenements: (parJour.get(iso) || []).sort((a, b) => a.debut.localeCompare(b.debut)) };
    });
    const ancienne = this.jourSelectionne?.iso;
    const dateAffichee = this.dateIso(this.dateAffichee);
    this.jourSelectionne = this.calendrier.find(j => j.iso === dateAffichee) || this.calendrier.find(j => j.iso === ancienne) || this.calendrier.find(j => j.iso === aujourdHui) || this.calendrier.find(j => j.evenements.length > 0) || this.calendrier[0] || null;
  }
  private aujourdhui(): Date { const date = new Date(); return new Date(date.getFullYear(), date.getMonth(), date.getDate()); }
  private dateIso(date: Date): string { return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}-${String(date.getDate()).padStart(2, '0')}`; }
}
