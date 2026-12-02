import { PreparationComponent } from './preparation.component';
import { Component, Input, OnInit, inject, DestroyRef, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { HttpClient } from '@angular/common/http';
import { finalize, Observable } from 'rxjs';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { TenantWorkspace, Department } from '../../core/models/workspace.model';
interface Version { version_number:number; filename:string; size_bytes:number; sha256:string; }
interface Doc { id:number; title:string; description:string; status:string; current_version:number; filename:string; department_id:number|null; owner_id:number; }
@Component({selector:'app-documents',standalone:true,imports:[CommonModule,FormsModule,PreparationComponent],templateUrl:'./documents.component.html',styleUrl:'./workspace.component.scss'})
export class DocumentsComponent implements OnInit {
 @Input({required:true}) workspace!:TenantWorkspace;
 private http=inject(HttpClient); private destroy=inject(DestroyRef);
 editor=signal<{id:number;version:number;title:string}|null>(null);
 prepare(d:Doc){this.editor.set({id:d.id,version:d.current_version,title:d.title});}
 rows=signal<Doc[]>([]); departments=signal<Department[]>([]); history=signal<Version[]>([]); historyId=signal<number|null>(null);
 busy=signal(false); error=signal(''); search=''; status='ACTIVE'; page=0; title=''; description=''; departmentId:number|null=null; file:File|null=null; versionFile:File|null=null;
 get base(){return `/api/v1/workspaces/${this.workspace.tenantId}/documents`;}
 can(p:string){return this.workspace.permissions.includes(p);}
 ngOnInit(){this.load(); if(this.can('USER_READ')) this.http.get<Department[]>(`/api/v1/workspaces/${this.workspace.tenantId}/departments`).pipe(takeUntilDestroyed(this.destroy)).subscribe({next:d=>this.departments.set(d.filter(x=>x.status==='ACTIVE')),error:()=>{}});}
 run<T>(request:Observable<T>, next:(v:T)=>void){if(this.busy())return;this.busy.set(true);this.error.set('');request.pipe(takeUntilDestroyed(this.destroy),finalize(()=>this.busy.set(false))).subscribe({next:v=>{this.busy.set(false);next(v);},error:e=>this.error.set(e?.error?.detail||e?.error?.message||`Request failed (${e.status})`)});}
 load(){this.historyId.set(null);this.history.set([]);this.run(this.http.get<Doc[]>(this.base,{params:{search:this.search,status:this.status,page:this.page,size:20}}),v=>this.rows.set(v));}
 filter(){this.page=0;this.load();}
 pick(e:Event,version=false){const f=(e.target as HTMLInputElement).files?.[0]??null;if(version)this.versionFile=f;else this.file=f;}
 upload(){if(!this.file)return;const f=new FormData();f.append('file',this.file);f.append('title',this.title);f.append('description',this.description);if(this.departmentId!==null)f.append('departmentId',String(this.departmentId));this.run(this.http.post(this.base,f),()=>{this.title='';this.description='';this.file=null;this.filter();});}
 versions(d:Doc){this.versionFile=null;this.run(this.http.get<Version[]>(`${this.base}/${d.id}/versions`),v=>{this.historyId.set(d.id);this.history.set(v);});}
 addVersion(id:number){if(!this.versionFile)return;const f=new FormData();f.append('file',this.versionFile);this.run(this.http.post(`${this.base}/${id}/versions`,f),()=>{this.versionFile=null;this.load();});}
 change(d:Doc){this.run(this.http.patch(`${this.base}/${d.id}/status`,null,{params:{status:d.status==='ACTIVE'?'ARCHIVED':'ACTIVE'}}),()=>this.load());}
 download(id:number,version:number,name:string,preview=false){this.run(this.http.get(`${this.base}/${id}/versions/${version}/download`,{responseType:'blob'}),blob=>{const url=URL.createObjectURL(blob);const a=document.createElement('a');a.href=url;if(preview){a.target='_blank';a.rel='noopener noreferrer';}else a.download=name;a.click();setTimeout(()=>URL.revokeObjectURL(url),60000);});}
}