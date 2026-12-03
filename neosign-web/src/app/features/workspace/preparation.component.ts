import {Component,Input,Output,EventEmitter,OnInit,OnDestroy,inject,signal,ViewChild,ElementRef,DestroyRef} from '@angular/core';
import {FormsModule} from '@angular/forms';
import {HttpClient} from '@angular/common/http';
import {takeUntilDestroyed} from '@angular/core/rxjs-interop';
import {forkJoin} from 'rxjs';
import {getDocument,GlobalWorkerOptions,PDFDocumentProxy,RenderTask,PDFDocumentLoadingTask} from 'pdfjs-dist';
interface Recipient {id:string;name:string;email:string}
interface Field {id:string;recipientId:string;type:string;page:number;x:number;y:number;width:number;height:number;required:boolean}
interface Draft {revision:number;recipients:Recipient[];fields:Field[]}
@Component({selector:'app-preparation',standalone:true,imports:[FormsModule],templateUrl:'./preparation.component.html',styleUrl:'./preparation.component.scss'})
export class PreparationComponent implements OnInit,OnDestroy {
 @Input({required:true}) base!:string; @Input({required:true}) title!:string; @Output() closed=new EventEmitter<void>();
 @ViewChild('canvas',{static:true}) canvas!:ElementRef<HTMLCanvasElement>; @ViewChild('sheet',{static:true}) sheet!:ElementRef<HTMLDivElement>;
 private http=inject(HttpClient);private destroy=inject(DestroyRef);private pdf?:PDFDocumentProxy;private task?:PDFDocumentLoadingTask;private renderTask?:RenderTask;private dead=false;
 busy=signal(true);error=signal('');notice=signal('');page=signal(1);pages=signal(0);zoom=signal(1);ready=signal(false);dirty=signal(false);revision=0;
 recipients=signal<Recipient[]>([]);fields=signal<Field[]>([]);selected=signal<string>('');recipientId='';name='';email='';type='SIGNATURE';
 types=['SIGNATURE','INITIALS','NAME','DATE','TEXT','CHECKBOX','COMPANY','JOB_TITLE'];
 members=signal<{id:number,email:string,full_name:string}[]>([]);memberError=signal('');
 selectMember(email:string){const m=this.members().find(x=>x.email===email);if(m){this.name=m.full_name;this.email=m.email;}}
 ngOnInit(){const root=this.base.split('/documents/')[0];this.http.get<{id:number,email:string,full_name:string}[]>(root+'/signing/eligible-recipients').pipe(takeUntilDestroyed(this.destroy)).subscribe({next:r=>this.members.set(r),error:()=>this.memberError.set('Unable to load eligible recipients')});GlobalWorkerOptions.workerSrc='/pdfjs/pdf.worker.min.mjs';forkJoin({pdf:this.http.get(this.base+'/download',{responseType:'arraybuffer'}),draft:this.http.get<Draft>(this.base+'/draft')}).pipe(takeUntilDestroyed(this.destroy)).subscribe({next:async r=>{try{this.task=getDocument({data:r.pdf,isEvalSupported:false});this.pdf=await this.task.promise;if(this.dead)return;this.pages.set(this.pdf.numPages);this.revision=r.draft.revision;this.recipients.set(r.draft.recipients);this.fields.set(r.draft.fields);this.recipientId=r.draft.recipients[0]?.id??'';await this.render();}catch(e){this.fail(e);}},error:e=>this.fail(e)});}
 fail(e:any){this.error.set(e?.error?.detail||e?.error?.message||e?.message||'Request failed');this.busy.set(false);}
 async render(){if(!this.pdf||this.dead)return;this.busy.set(true);this.ready.set(false);try{const p=await this.pdf.getPage(this.page());if(this.dead)return;const v=p.getViewport({scale:this.zoom()});const c=this.canvas.nativeElement;c.width=Math.ceil(v.width);c.height=Math.ceil(v.height);this.renderTask=p.render({canvas:c,viewport:v});await this.renderTask.promise;if(!this.dead)this.ready.set(true);}catch(e){if(!this.dead)this.fail(e);}finally{this.busy.set(false);}}
 navigate(n:number){if(this.busy()||n<1||n>this.pages())return;this.page.set(n);this.selected.set('');void this.render();}
 scale(n:number){if(this.busy())return;this.zoom.set(Math.max(.5,Math.min(2,n)));void this.render();}
 addRecipient(){if(this.busy()||!this.name.trim()||!/^\S+@\S+\.\S+$/.test(this.email)||this.recipients().length>=50||this.recipients().some(r=>r.email.toLowerCase()===this.email.toLowerCase()))return;const id=crypto.randomUUID();this.recipients.update(a=>[...a,{id,name:this.name.trim(),email:this.email.trim()}]);this.recipientId=id;this.name='';this.email='';this.dirty.set(true);}
 add(e:MouseEvent){if(!this.ready()||this.busy()||!this.recipientId||this.fields().length>=500)return;const b=this.sheet.nativeElement.getBoundingClientRect();const id=crypto.randomUUID();this.fields.update(a=>[...a,{id,recipientId:this.recipientId,type:this.type,page:this.page(),x:Math.max(0,Math.min(.76,(e.clientX-b.left)/b.width)),y:Math.max(0,Math.min(.94,(e.clientY-b.top)/b.height)),width:.24,height:.06,required:true}]);this.selected.set(id);this.dirty.set(true);}
 change(id:string,patch:Partial<Field>){if(this.busy())return;this.fields.update(a=>a.map(f=>{if(f.id!==id)return f;const n={...f,...patch};n.width=Math.max(.01,Math.min(1,n.width));n.height=Math.max(.01,Math.min(1,n.height));n.x=Math.max(0,Math.min(1-n.width,n.x));n.y=Math.max(0,Math.min(1-n.height,n.y));return n;}));this.dirty.set(true);}
 drag(e:PointerEvent,f:Field,resize=false){e.stopPropagation();e.preventDefault();if(this.busy())return;this.selected.set(f.id);const el=e.currentTarget as HTMLElement;el.setPointerCapture(e.pointerId);const b=this.sheet.nativeElement.getBoundingClientRect(),x=e.clientX,y=e.clientY;const move=(m:PointerEvent)=>{if(m.pointerId!==e.pointerId)return;const dx=(m.clientX-x)/b.width,dy=(m.clientY-y)/b.height;this.change(f.id,resize?{width:Math.min(1-f.x,f.width+dx),height:Math.min(1-f.y,f.height+dy)}:{x:f.x+dx,y:f.y+dy});};const end=()=>{el.removeEventListener('pointermove',move);el.removeEventListener('lostpointercapture',end);};el.addEventListener('pointermove',move);el.addEventListener('lostpointercapture',end);}
 remove(id:string){this.fields.update(a=>a.filter(f=>f.id!==id));this.selected.set('');this.dirty.set(true);}
 color(id:string){return ['#2563eb','#15803d','#9333ea','#b45309','#be123c'][Math.max(0,this.recipients().findIndex(r=>r.id===id))%5];}
 save(){if(this.busy()||!this.ready())return;this.busy.set(true);this.error.set('');this.notice.set('');this.http.put<Draft>(this.base+'/draft',{revision:this.revision,recipients:this.recipients(),fields:this.fields()}).pipe(takeUntilDestroyed(this.destroy)).subscribe({next:d=>{this.revision=d.revision;this.dirty.set(false);this.busy.set(false);this.notice.set('Draft saved');},error:e=>this.fail(e)});}
 close(){if(!this.busy()&&(!this.dirty()||confirm('Discard unsaved changes?')))this.closed.emit();}
 ngOnDestroy(){this.dead=true;this.renderTask?.cancel();void this.task?.destroy();}
}