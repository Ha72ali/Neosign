import {Component,Input,OnInit,inject,DestroyRef} from '@angular/core';
import {FormsModule} from '@angular/forms';
import {HttpClient} from '@angular/common/http';
import {takeUntilDestroyed} from '@angular/core/rxjs-interop';
import {TenantWorkspace} from '../../core/models/workspace.model';
import {AuthService} from '../../core/auth/auth.service';
@Component({selector:'app-signing',standalone:true,imports:[FormsModule],template:`
<section class="panel"><h2>Signing Requests</h2><p>Prepare routing and manage approval tasks. Signing submission will be enabled in Phase 6B.</p>
@if(error){<p role="alert">{{error}}</p>}
<button (click)="refresh()" [disabled]="busy">Refresh</button>
@if(canCreate){<h3>Create request from saved draft</h3><select [ngModel]="selected" (ngModelChange)="choose($event)"><option [ngValue]="null">Select draft</option>@for(d of drafts;track $index){<option [ngValue]="d">{{d.title}} · V{{d.version_number}}</option>}</select>
@if(selected){<input [(ngModel)]="title" placeholder="Request title" maxlength="200"/>@for(r of routes;track r.recipientId){<p>{{r.name}} ({{r.email}}) — {{r.action}} <label>Routing order <input type="number" min="1" max="50" [(ngModel)]="r.order"/></label></p>}<button (click)="create()" [disabled]="busy">Create request</button><p>Same order = parallel; different orders = sequential.</p>}}
<h3>Requests</h3>@for(r of requests;track r.id){<p>{{r.title}} · {{r.status}} @if(r.created_by===auth.currentUser()?.userId && canCreate){@if(r.status==='DRAFT'){<button [disabled]="busy" (click)="action(r.id,'send')">Send approval request</button>}@if(r.status==='DRAFT'||r.status==='SENT'){<button [disabled]="busy" (click)="action(r.id,'cancel')">Cancel</button>}}</p>}@empty{<p>No requests.</p>}
<h3>My Tasks</h3>@for(r of tasks;track r.id){<p>{{r.title}} · {{r.action_type}} @if(r.action_type==='APPROVE'){<button [disabled]="busy" (click)="action(r.id,'act','APPROVE')">Approve</button><button [disabled]="busy" (click)="action(r.id,'act','REJECT')">Reject</button>}</p>}@empty{<p>No pending tasks.</p>}</section>` ,styles:[`section{background:white;padding:24px;border-radius:12px}button,input,select{padding:8px;margin:5px;border:1px solid #aab8c5;border-radius:5px}button{background:#102a43;color:white;cursor:pointer}button:disabled{opacity:.5}p{line-height:1.6}`]})
export class SigningComponent implements OnInit{
 @Input({required:true}) workspace!:TenantWorkspace;
 readonly auth=inject(AuthService);private http=inject(HttpClient);private destroy=inject(DestroyRef);
 drafts:any[]=[];requests:any[]=[];tasks:any[]=[];routes:any[]=[];selected:any=null;title='';error='';busy=false;
 get base(){return '/api/v1/workspaces/'+this.workspace.tenantId+'/signing';}get canCreate(){return this.workspace.permissions.includes('SIGNING_REQUEST_CREATE');}
 ngOnInit(){this.refresh();}
 refresh(){this.error='';this.http.get<any[]>(this.base).pipe(takeUntilDestroyed(this.destroy)).subscribe({next:x=>this.requests=x,error:e=>this.fail(e)});this.http.get<any[]>(this.base+'/tasks').pipe(takeUntilDestroyed(this.destroy)).subscribe({next:x=>this.tasks=x,error:e=>this.fail(e)});if(this.canCreate)this.http.get<any[]>(this.base+'/drafts').pipe(takeUntilDestroyed(this.destroy)).subscribe({next:x=>this.drafts=x,error:e=>this.fail(e)});}
 choose(d:any){this.selected=d;this.routes=[];if(!d)return;this.title=d.title;try{const p=typeof d.payload==='string'?JSON.parse(d.payload):d.payload;this.routes=p.recipients.map((r:any,i:number)=>({recipientId:r.id,name:r.name,email:r.email,action:p.fields.some((f:any)=>f.recipientId===r.id)?'SIGN':'APPROVE',order:i+1}));}catch{this.error='Draft could not be read';this.selected=null;}}
 create(){if(!this.selected)return;this.post(this.base,{documentId:this.selected.document_id,version:this.selected.version_number,revision:this.selected.revision,title:this.title,routes:this.routes.map(r=>({recipientId:r.recipientId,action:r.action,order:r.order}))});}
 action(id:number,path:string,action?:string){if(!confirm('Confirm '+(action||path)+'?'))return;this.post(this.base+'/'+id+'/'+path,action?{action}:{});}
 post(url:string,body:any){if(this.busy)return;this.busy=true;this.error='';this.http.post(url,body).pipe(takeUntilDestroyed(this.destroy)).subscribe({next:()=>{this.busy=false;this.selected=null;this.refresh();},error:e=>{this.busy=false;this.fail(e);}});}
 fail(e:any){this.error=e.error?.message||'Request failed (HTTP '+e.status+')';}
}