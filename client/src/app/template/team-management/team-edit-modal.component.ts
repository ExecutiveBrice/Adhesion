import { Component, DestroyRef, inject, OnInit, output } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { NgbActiveModal } from '@ng-bootstrap/ng-bootstrap';
import { Team, TeamEdit, TeamPerson, TeamService, teamError } from '../../_services/team.service';
import { registerApiViewRefresh } from '../../_services/api-render.service';
import { ToastService } from '../../_services/toast.service';
import { UtilisateurSelectionnable } from '../../models/utilisateurSelectionnable';
import { UserCheckboxDropdownComponent } from '../user-checkbox-dropdown/user-checkbox-dropdown.component';

export type TeamEditResult = { deleted: true } | { team: Team };

@Component({ selector: 'app-team-edit-modal', imports: [FormsModule, UserCheckboxDropdownComponent], templateUrl: './team-edit-modal.component.html' })
export class TeamEditModalComponent implements OnInit {
  private refresh = registerApiViewRefresh();
  private api = inject(TeamService);
  private toasts = inject(ToastService);
  private destroyRef = inject(DestroyRef);
  readonly modal = inject(NgbActiveModal);
  activityId!: number;
  readonly chatReset = output<Team>();
  team?: Team;
  initialName = '';
  people: TeamPerson[] = [];
  form!: TeamEdit;
  busy = false;
  error = '';

  ngOnInit() {
    const team = this.team;
    this.form = { id: team?.id, nom: team?.nom ?? this.initialName, description: team?.description ?? '',
      encadrants: [...(team?.encadrants ?? [])], referents: [...(team?.referents ?? [])],
      chatActif: team?.chatActif ?? false };
  }
  selectedStaff(type: 'encadrants' | 'referents') {
    return this.people.filter(person => this.form[type].includes(person.id));
  }
  selectStaff(type: 'encadrants' | 'referents', selection: UtilisateurSelectionnable[]) {
    this.form[type] = selection.map(person => person.id);
  }
  save() {
    if (this.busy || this.team?.canManage === false || !this.form.nom.trim()) return;
    this.busy = true; this.error = '';
    this.api.save(this.activityId, this.form).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: team => this.modal.close({ team } satisfies TeamEditResult),
      error: error => { this.error = teamError(error); this.busy = false; }
    });
  }
  resetChat() {
    const team = this.team;
    if (this.busy || !team?.canManage || !team.chatId
      || !confirm(`Réinitialiser le chat de l’équipe ${team.nom} ? Tous ses messages seront définitivement supprimés.`)) return;
    this.busy = true; this.error = '';
    this.api.resetChat(this.activityId, team.id, team.chatId).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: updated => {
        this.team = updated;
        this.busy = false;
        this.chatReset.emit(updated);
        this.toasts.success('Chat d’équipe réinitialisé.');
      },
      error: error => { this.error = teamError(error); this.busy = false; }
    });
  }
  deleteTeam() {
    const team = this.team;
    if (this.busy || !team?.canManage || team.principale
      || !confirm(`Supprimer l’équipe ${team.nom} ? Son historique sera conservé.`)) return;
    this.busy = true; this.error = '';
    this.api.archive(this.activityId, team.id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: () => this.modal.close({ deleted: true } satisfies TeamEditResult),
      error: error => { this.error = teamError(error); this.busy = false; }
    });
  }
}
