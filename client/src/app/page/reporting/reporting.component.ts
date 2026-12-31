import { Component, OnInit, inject } from '@angular/core';
import { DecimalPipe } from '@angular/common';
import Chart from 'chart.js/auto';
import { HttpErrorResponse } from '@angular/common/http';
import { registerApiViewRefresh } from 'src/app/_services/api-render.service';
import { ReportingService } from 'src/app/_services/reporting.service';
import { AdherentService } from 'src/app/_services/adherent.service';
import { SectionManagementService } from 'src/app/_services/section-management.service';
import { ExcelService } from 'src/app/_services/excel.service';
import { ToastService } from 'src/app/_services/toast.service';
import { ReportingActivite, ReportingAdhesionExport } from 'src/app/models';

const ADHESION_EXPORT_COLUMNS: (keyof ReportingAdhesionExport)[] = [
  'nomActivite', 'nomAdherent', 'prenomAdherent', 'emailAdherent', 'statutActuel',
  'dateReglement1', 'dateReglement2', 'dateReglement3',
  'paiement1', 'paiement2', 'paiement3',
  'typeReglement1', 'typeReglement2', 'typeReglement3', 'remarqueSecretariat'
];

interface ReportingGroup {
  nom: string;
  activites: ReportingActivite[];
  total: ReportingActivite;
}

@Component({
  selector: 'app-reporting',
  templateUrl: './reporting.component.html',
  styleUrls: ['./reporting.component.css'],
  imports: [DecimalPipe]
})
export class ReportingComponent implements OnInit {
  private readonly apiViewRefresh = registerApiViewRefresh();
  private readonly toastr = inject(ToastService);
  private readonly excelService = inject(ExcelService);
  private readonly adherentService = inject(AdherentService);
  private readonly reportingService = inject(ReportingService);
  private readonly sectionManagement = inject(SectionManagementService);

  chart: Chart | undefined;
  dataBasket: ReportingActivite[] = [];
  dataGeneral: ReportingActivite[] = [];
  reportingGroups: ReportingGroup[] = [];
  totalGeneral = this.emptyTotal();
  label: string[] = [];
  initiee: number[] = [];
  payee: number[] = [];
  validee: number[] = [];
  loader = false;
  canExport = false;

  ngOnInit(): void {
    this.sectionManagement.sections().subscribe({
      next: sections => this.canExport = sections.length > 0,
      error: () => this.canExport = false
    });
    this.reportingService.getAllBasket().subscribe({
      next: data => { this.dataBasket = data; this.buildReportingGroups(); },
      error: () => undefined
    });
    this.reportingService.getAllGeneral().subscribe({
      next: data => { this.dataGeneral = data; this.buildReportingGroups(); },
      error: () => undefined
    });
    this.reportingService.getAllAdhesions().subscribe({
      next: data => {
        data.forEach(adh => {
          this.initiee.push(adh.nbInitiee);
          this.payee.push(adh.nbPayee);
          this.validee.push(adh.nbValidee);
          this.label.push(adh.x);
        });
        this.chart = new Chart('canvas', {
          type: 'line',
          data: { labels: this.label, datasets: [
            { label: 'Initiées', data: this.initiee },
            { label: 'Payées', data: this.payee },
            { label: 'Validées', data: this.validee }
          ] }
        });
      },
      error: () => undefined
    });
  }

  percentage(value: number, total: number): number {
    return total ? (value / total) * 100 : 0;
  }

  exportAsXLSX(): void {
    this.loader = true;
    this.adherentService.getAllExportLite().subscribe({
      next: data => {
        this.loader = false;
        this.excelService.exportAsExcelFile(data.map(adherent => ({
          activite1: adherent.activite1,
          statutAdhesion1: adherent.statutAdhesion1,
          activite2: adherent.activite2,
          statutAdhesion2: adherent.statutAdhesion2,
          activite3: adherent.activite3,
          statutAdhesion3: adherent.statutAdhesion3,
          activite4: adherent.activite4,
          statutAdhesion4: adherent.statutAdhesion4,
          activite5: adherent.activite5,
          statutAdhesion5: adherent.statutAdhesion5,
          activitesNm1: adherent.activitesNm1,
          nom: adherent.nom,
          prenom: adherent.prenom,
          genre: adherent.genre,
          email: adherent.email,
          telephone: adherent.telephone,
          lieuNaissance: adherent.lieuNaissance,
          dateNaissance: adherent.naissance,
          majorite: adherent.majorite,
          adresse: adherent.adresse,
          cp: adherent.cp,
          ville: adherent.ville,
          id: adherent.id
        })), 'adherents');
      },
      error: (error: HttpErrorResponse) => {
        this.loader = false;
        this.toastr.error("Une erreur est survenue, recharger la page et recommencez. si le problème persiste contactez l'administrateur<br />" + error.message, 'Erreur');
      }
    });
  }

  exportAdhesionsAsXLSX(): void {
    this.loader = true;
    this.reportingService.getAdhesionsExport().subscribe({
      next: data => {
        this.loader = false;
        const rows = data.map(adhesion => Object.fromEntries(
          ADHESION_EXPORT_COLUMNS.map(column => [column, adhesion[column] ?? ''])
        ));
        this.excelService.exportAsExcelFile(rows, 'adhesions', ADHESION_EXPORT_COLUMNS);
      },
      error: (error: HttpErrorResponse) => {
        this.loader = false;
        this.toastr.error("Une erreur est survenue, rechargez la page et recommencez. Si le problème persiste, contactez l'administrateur<br />" + error.message, 'Erreur');
      }
    });
  }

  private buildReportingGroups(): void {
    const groups = new Map<string, ReportingGroup>();
    [...this.dataGeneral, ...this.dataBasket]
      .sort((a, b) => (a.groupe || 'Sans groupe').localeCompare(b.groupe || 'Sans groupe') || a.nomActivite.localeCompare(b.nomActivite))
      .forEach(activite => {
        const nom = activite.groupe || 'Sans groupe';
        const group = groups.get(nom) ?? { nom, activites: [], total: this.emptyTotal() };
        const nomActivite = activite.nomActivite.trim();
        const activiteRegroupee = group.activites.find(({ nomActivite: nomExistant }) =>
          nomExistant.localeCompare(nomActivite, undefined, { sensitivity: 'accent' }) === 0
        );

        if (activiteRegroupee) {
          this.addToTotal(activiteRegroupee, activite);
        } else {
          const nouvelleActivite = this.emptyTotal();
          nouvelleActivite.nomActivite = nomActivite;
          nouvelleActivite.groupe = activite.groupe;
          this.addToTotal(nouvelleActivite, activite);
          group.activites.push(nouvelleActivite);
        }
        this.addToTotal(group.total, activite);
        groups.set(nom, group);
      });
    this.reportingGroups = [...groups.values()];
    this.totalGeneral = this.emptyTotal();
    this.reportingGroups.forEach(group => this.addToTotal(this.totalGeneral, group.total));
  }

  private emptyTotal(): ReportingActivite {
    return { nomActivite: '', groupe: '', nbInitee: 0, nbPayee: 0, nbValidee: 0, nbF: 0, nbM: 0, cotisations: 0 };
  }

  private addToTotal(total: ReportingActivite, activite: ReportingActivite): void {
    total.nbInitee += activite.nbInitee;
    total.nbPayee += activite.nbPayee;
    total.nbValidee += activite.nbValidee;
    total.nbF += activite.nbF;
    total.nbM += activite.nbM;
    total.cotisations += activite.cotisations;
  }
}
