import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { MatTabsModule } from '@angular/material/tabs';
import { ProfileApi } from '../../core/api/profile-api';
import { CrudSection } from '../../shared/crud-section';
import { MasterResumePanel } from './master-resume-panel';
import { PersonalTab } from './personal-tab';
import { certificationConfig, educationConfig, employmentConfig, projectConfig } from './profile-sections';
import { PageIcon } from '../../shared/page-icon';


@Component({
  selector: 'app-profile',
  imports: [MatTabsModule, CrudSection, PersonalTab, MasterResumePanel, PageIcon],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <h1><app-page-icon feature="profile" />User Profile</h1>
    <p class="muted intro">Everything here is written and approved by you. Resumes and cover letters can only use these facts.</p>
    <section class="card">
      <mat-tab-group animationDuration="0ms" mat-stretch-tabs="false" dynamicHeight>
        <mat-tab label="Personal">
          <ng-template matTabContent><div class="pane"><app-personal-tab /></div></ng-template>
        </mat-tab>
        <mat-tab label="Education">
          <ng-template matTabContent><div class="pane"><app-crud-section [config]="education" /></div></ng-template>
        </mat-tab>
        <mat-tab label="Employment">
          <ng-template matTabContent><div class="pane"><app-crud-section [config]="employment" /></div></ng-template>
        </mat-tab>
        <mat-tab label="Projects">
          <ng-template matTabContent><div class="pane"><app-crud-section [config]="projects" /></div></ng-template>
        </mat-tab>
        <mat-tab label="Certifications">
          <ng-template matTabContent><div class="pane"><app-crud-section [config]="certifications" /></div></ng-template>
        </mat-tab>
        <mat-tab label="Master resume">
          <ng-template matTabContent><div class="pane"><app-master-resume-panel /></div></ng-template>
        </mat-tab>
      </mat-tab-group>
    </section>
  `,
  styles: `
    .intro { margin: 4px 0 20px; max-width: 720px; }
    .pane { padding: 1.25rem .25rem .5rem; }
  `,
})
export class Profile {
  private readonly api = inject(ProfileApi);

  protected readonly education = educationConfig(this.api.education);
  protected readonly employment = employmentConfig(this.api.employment);
  protected readonly projects = projectConfig(this.api.projects);
  protected readonly certifications = certificationConfig(this.api.certifications);
}
