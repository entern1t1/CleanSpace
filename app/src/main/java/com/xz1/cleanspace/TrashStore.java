package com.xz1.cleanspace;

import java.io.*;
import java.nio.file.*;
import java.nio.file.attribute.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Recoverable cleanup for regular direct-source files only. Journal and vaults are app-private. */
final class TrashStore {
    private static final LinkOption[] NOFOLLOW={LinkOption.NOFOLLOW_LINKS};
    private static final int LIMIT=1200;
    private final Path journal;
    private final List<Path> vaults=new ArrayList<>();
    private static final String FILE="payload";
    static final class Entry {
        final String id,name,original,scope,path,root,rootIdentity,vault,identity,hash,state;
        final long bytes,modified,created;
        Entry(String id,String name,String original,String scope,String path,String root,String rootIdentity,String vault,String identity,String hash,long bytes,long modified,long created,String state) {
            this.id=id;this.name=name;this.original=original;this.scope=scope;this.path=path;this.root=root;this.rootIdentity=rootIdentity;this.vault=vault;this.identity=identity;this.hash=hash;this.bytes=bytes;this.modified=modified;this.created=created;this.state=state;
        }
        Entry state(String v){return new Entry(id,name,original,scope,path,root,rootIdentity,vault,identity,hash,bytes,modified,created,v);}
    }
    TrashStore(File journalDir,File... appPrivateQuarantines)throws IOException {
        journal=directory(journalDir.toPath());
        vaults.add(directory(journal.resolve("vault")));
        if(appPrivateQuarantines!=null)for(File f:appPrivateQuarantines)if(f!=null)try{Path p=directory(f.toPath());if(!vaults.contains(p))vaults.add(p);}catch(IOException ignored){}
    }
    static Path directory(Path p)throws IOException{
        Path abs=p.toAbsolutePath().normalize();
        if(!Files.exists(abs,NOFOLLOW))Files.createDirectories(abs);
        if(!Files.isDirectory(abs,NOFOLLOW)||!abs.toRealPath().equals(abs))throw new IOException("隔离目录不是可信目录");
        return abs;
    }
    static BasicFileAttributes attrs(Path p)throws IOException{
        BasicFileAttributes a=Files.readAttributes(p,BasicFileAttributes.class,NOFOLLOW);
        if(!a.isRegularFile()||a.isSymbolicLink()||a.fileKey()==null)throw new IOException("无法核对普通文件身份");
        return a;
    }
    static String identity(BasicFileAttributes a){return a.fileKey().toString();}
    static void exact(Entry e,Path p)throws IOException{
        BasicFileAttributes a=attrs(p);
        if(!e.identity.equals(identity(a))||a.size()!=e.bytes||a.lastModifiedTime().toMillis()!=e.modified)throw new IOException("文件身份、大小或日期已变化");
    }
    static boolean present(Path p){return Files.exists(p,NOFOLLOW);}
    static String digest(Path p,long size,AtomicBoolean cancel)throws Exception{
        MessageDigest md=MessageDigest.getInstance("SHA-256");long total=0;
        try(InputStream in=Files.newInputStream(p,LinkOption.NOFOLLOW_LINKS)){byte[] buf=new byte[65536];int n;while((n=in.read(buf))!=-1){if(cancel!=null&&cancel.get())throw new IOException("已取消");total+=n;if(total>size)throw new IOException("文件长度变化");md.update(buf,0,n);}}
        if(total!=size)throw new IOException("文件长度变化");StringBuilder s=new StringBuilder(64);for(byte x:md.digest()){s.append(Character.forDigit(x>>>4&15,16));s.append(Character.forDigit(x&15,16));}return s.toString();
    }
    static void verify(Entry e,Path p,AtomicBoolean cancel)throws Exception{
        exact(e,p);if(!e.hash.equals(digest(p,e.bytes,cancel)))throw new IOException("文件内容已变化");exact(e,p);
    }
    static boolean extraProtected(String path,String name){
        CleanerCore.Type t=CleanerCore.type(name);if(t==CleanerCore.Type.AUDIO||t==CleanerCore.Type.BOOK)return true;
        String[] parts=path.replace('\\','/').toLowerCase(Locale.ROOT).split("/+");
        for(String part:parts)if(Arrays.asList("music","books","book","audiobooks","audiobook","lyrics","covers","reader-cache","music-cache","book-cache","sound-cache","stow","koofr","trash","cleanspace-trash","clean-space","com.xz1.cleanspace").contains(part))return true;
        return false;
    }
    static void checkProtection(CleanerCore.Rules rules,String scope,String relative,Path original,String name)throws IOException{
        if(relative.isEmpty()||rules.special(name)||rules.protectedPath(scope,relative)||rules.protectedPath("",original.toString())||extraProtected(original.toString(),name))throw new IOException("受保护文件排除");
    }
    static Path canonicalOriginal(Entry e,CleanerCore.Rules rules)throws IOException{
        Path root=Paths.get(e.root).toAbsolutePath().normalize(), original=Paths.get(e.original).toAbsolutePath().normalize();
        if(!original.startsWith(root)||original.equals(root)||!original.getFileName().toString().equals(e.name)||!root.relativize(original).toString().replace(File.separatorChar,'/').equals(e.path))throw new IOException("原路径不一致");
        if(!Files.isDirectory(root,NOFOLLOW)||!root.toRealPath().equals(root)||!e.rootIdentity.equals(DirectSource.identity(root.toFile()))||!Files.isDirectory(original.getParent(),NOFOLLOW)||!original.getParent().toRealPath().equals(original.getParent()))throw new IOException("原目录已变化或不可用");
        if(present(original)&&(Files.isSymbolicLink(original)||!original.toRealPath().equals(original)))throw new IOException("原路径不是安全文件");
        checkProtection(rules,e.scope,e.path,original,e.name);return original;
    }
    static boolean qualifies(CleanerCore.Item item,CleanerCore.Node n,CleanerCore.Rules rules){
        long now=System.currentTimeMillis();
        return item.kinds.contains(CleanerCore.Kind.JUNK)&&rules.junk(n,now)
          ||item.kinds.contains(CleanerCore.Kind.APK)&&CleanerCore.type(n.name)==CleanerCore.Type.APK
          ||item.kinds.contains(CleanerCore.Kind.LARGE)&&n.bytes>=rules.large
          ||item.kinds.contains(CleanerCore.Kind.RESIDUAL)&&rules.residual(n)
          ||item.kinds.contains(CleanerCore.Kind.RULE)&&rules.custom(n)
          ||item.kinds.contains(CleanerCore.Kind.DUPLICATE)&&item.keeper!=null&&!item.hash.isEmpty();
    }
    static CleanerCore.Node candidate(CleanerCore.Item item,CleanerCore.Rules rules)throws Exception{
        if(!(item.ref.source instanceof DirectSource)||item.ref.node.dir||!item.selectable())throw new IOException("仅支持直接存储中的普通文件，目录和 SAF 不可恢复清理");
        CleanerCore.Node n=item.ref.node,actual=item.ref.source.stat(n);
        if(!item.ref.sourceKey.equals(item.ref.source.key())||!CleanerCore.unchanged(n,actual)||actual.modified<=0||rules.protectedRef(new CleanerCore.Ref(item.ref.source,actual))||!qualifies(item,actual,rules))throw new IOException("文件或清理条件已变化");
        Path p=Paths.get(n.id).toAbsolutePath().normalize();checkProtection(rules,item.ref.source.label(),n.path,p,n.name);
        if(!p.toRealPath().equals(p))throw new IOException("原位置有符号链接");attrs(p);return actual;
    }
    // Probe both atomic rename and non-overwrite hard-link recovery before risking any user file.
    static void probe(Path vault)throws IOException{
        if(!vault.toRealPath().equals(vault)||!Files.isDirectory(vault,NOFOLLOW))throw new IOException("隔离位置不安全");
        Path dir=null,first=null,second=null,link=null;
        try {
            dir=privateSlot(vault,"probe-"); first=dir.resolve("a");second=dir.resolve("b");link=dir.resolve("c");
            Files.createFile(first);Files.move(first,second,StandardCopyOption.ATOMIC_MOVE);
            Files.createLink(link,second);if(!Files.isSameFile(link,second))throw new IOException("安全恢复方式不可用");
            try{Files.createLink(link,second);throw new IOException("系统未拒绝覆盖链接");}catch(FileAlreadyExistsException expected){}
        }catch(UnsupportedOperationException e){throw new IOException("该文件系统不支持安全恢复",e);}
        finally{if(link!=null)Files.deleteIfExists(link);if(second!=null)Files.deleteIfExists(second);if(first!=null)Files.deleteIfExists(first);if(dir!=null)Files.deleteIfExists(dir);}
    }
    static Path privateSlot(Path parent,String prefix)throws IOException{
        // The supplied parent is an app-private internal or app-specific directory, not a public hidden folder.
        // Unique new directory prevents ATOMIC_MOVE's implementation-dependent target replacement semantics.
        Path d=Files.createTempDirectory(parent,prefix);
        if(!d.toRealPath().equals(d)||!Files.isDirectory(d,NOFOLLOW))throw new IOException("隔离子目录无效");
        try{
            Set<PosixFilePermission> ps=Files.getPosixFilePermissions(d,NOFOLLOW);
            if(ps.contains(PosixFilePermission.GROUP_WRITE)||ps.contains(PosixFilePermission.OTHERS_WRITE)){
                Files.setPosixFilePermissions(d,EnumSet.of(PosixFilePermission.OWNER_READ,PosixFilePermission.OWNER_WRITE,PosixFilePermission.OWNER_EXECUTE));
                ps=Files.getPosixFilePermissions(d,NOFOLLOW);
                if(ps.contains(PosixFilePermission.GROUP_WRITE)||ps.contains(PosixFilePermission.OTHERS_WRITE)){Files.deleteIfExists(d);throw new IOException("不能建立私有隔离子目录");}
            }
        }catch(UnsupportedOperationException ignored){ // app-specific provider isolation still required; hardlink probe rejects unsupported filesystems
        }
        return d;
    }
    private Path vaultFor(Path original)throws IOException{
        IOException problem=new IOException("原位置与隔离位置不在同一支持安全恢复的文件系统");
        for(Path v:vaults)try{
            if(Files.getFileStore(original).equals(Files.getFileStore(v))){probe(v);return v;}
        }catch(Exception ex){problem=new IOException("该文件系统不支持原子移动和无覆盖恢复",ex);}
        throw problem;
    }
    synchronized boolean available(CleanerCore.Item item,CleanerCore.Rules rules){
        try{CleanerCore.Node n=candidate(item,rules);vaultFor(Paths.get(n.id));return true;}catch(Exception e){return false;}
    }
    private Path meta(String id)throws IOException{
        if(id==null||!id.matches("[0-9a-f-]{36}"))throw new IOException("记录 ID 无效");return journal.resolve(id+".properties");
    }
    private Path payload(Entry e)throws IOException{
        Path dir=Paths.get(e.vault).toAbsolutePath().normalize();
        if(dir.getParent()==null||!vaults.contains(dir.getParent())||!dir.getFileName().toString().startsWith("slot-"+e.id+"-")||!Files.isDirectory(dir,NOFOLLOW)||!dir.toRealPath().equals(dir))throw new IOException("隔离路径无效");
        return dir.resolve(FILE);
    }
    void save(Entry e)throws IOException{
        Properties p=new Properties();p.setProperty("id",e.id);p.setProperty("name",e.name);p.setProperty("original",e.original);p.setProperty("scope",e.scope);p.setProperty("path",e.path);p.setProperty("root",e.root);p.setProperty("rootIdentity",e.rootIdentity);p.setProperty("vault",e.vault);p.setProperty("identity",e.identity);p.setProperty("hash",e.hash);p.setProperty("bytes",Long.toString(e.bytes));p.setProperty("modified",Long.toString(e.modified));p.setProperty("created",Long.toString(e.created));p.setProperty("state",e.state);
        Path dest=meta(e.id),temp=Files.createTempFile(journal,"meta-",".part");
        try{
            try(FileOutputStream out=new FileOutputStream(temp.toFile())){p.store(out,"CleanSpace quarantine journal");out.getFD().sync();}
            Files.move(temp,dest,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        }finally{Files.deleteIfExists(temp);}
    }
    Entry load(Path f)throws IOException{
        if(Files.isSymbolicLink(f)||!Files.isRegularFile(f,NOFOLLOW)||Files.size(f)>64*1024)throw new IOException("无效的隔离记录");
        Properties p=new Properties();try(InputStream in=Files.newInputStream(f,LinkOption.NOFOLLOW_LINKS)){p.load(in);}
        try{
            String id=p.getProperty("id"),hash=p.getProperty("hash"),state=p.getProperty("state");
            if(!f.equals(meta(id))||hash==null||!hash.matches("[a-f0-9]{64}")||!Arrays.asList("PENDING","MOVED","RESTORING","PURGING","RESTORED","PURGED").contains(state))throw new IOException("无效的隔离元数据");
            Entry e=new Entry(id,p.getProperty("name"),p.getProperty("original"),p.getProperty("scope"),p.getProperty("path"),p.getProperty("root"),p.getProperty("rootIdentity"),p.getProperty("vault"),p.getProperty("identity"),hash,Long.parseLong(p.getProperty("bytes")),Long.parseLong(p.getProperty("modified")),Long.parseLong(p.getProperty("created")),state);
            if(e.bytes<0||e.modified<=0||e.created<=0||e.name==null||e.original==null||e.scope==null||e.path==null||e.root==null||e.rootIdentity==null||e.rootIdentity.isEmpty()||e.vault==null||e.identity==null)throw new IOException("无效的隔离记录");return e;
        }catch(RuntimeException ex){throw new IOException("无效的隔离记录",ex);}
    }
    synchronized Entry move(CleanerCore.Item item,CleanerCore.Rules rules,AtomicBoolean cancel)throws Exception{
        CleanerCore.Node n=candidate(item,rules);DirectSource source=(DirectSource)item.ref.source;Path original=Paths.get(n.id).toAbsolutePath().normalize();Path vault=vaultFor(original);
        try(DirectoryStream<Path> ds=Files.newDirectoryStream(journal,"*.properties")){int count=0;for(Path ignored:ds)if(++count>=LIMIT)throw new IOException("回收站记录已满，请先清理或恢复");}
        BasicFileAttributes a=attrs(original);String hash=digest(original,a.size(),cancel);
        if(item.keeper!=null&&!item.hash.isEmpty()){
            CleanerCore.Node k=item.keeper.source.stat(item.keeper.node);
            if(!item.keeper.sourceKey.equals(item.keeper.source.key())||!CleanerCore.sameIdentity(item.keeper.node,k)||k.dir||k.bytes!=n.bytes||!item.hash.equals(hash)||!item.hash.equals(CleanerCore.digest(new CleanerCore.Ref(item.keeper.source,k),cancel))||!CleanerCore.sameIdentity(k,item.keeper.source.stat(k)))throw new IOException("重复组保留文件已变化");
        }
        String id=UUID.randomUUID().toString();Path slot=privateSlot(vault,"slot-"+id+"-");
        Entry entry=new Entry(id,n.name,original.toString(),source.label(),n.path,source.rootPath,source.rootIdentity,slot.toString(),identity(a),hash,a.size(),a.lastModifiedTime().toMillis(),System.currentTimeMillis(),"PENDING");
        Path target=slot.resolve(FILE);
        try{
            if(entry.bytes!=n.bytes||entry.modified!=n.modified)throw new IOException("扫描后文件已变化");
            save(entry); // durable journal first; if interrupted after rename, entries() recovers state.
            canonicalOriginal(entry,rules);verify(entry,original,cancel);
            if(cancel!=null&&cancel.get())throw new IOException("已取消");
            candidate(item,rules);exact(entry,original);
            if(present(target))throw new IOException("隔离目标已占用");
            Files.move(original,target,StandardCopyOption.ATOMIC_MOVE);
            verify(entry,target,null);save(entry.state("MOVED"));return entry.state("MOVED");
        }catch(Exception ex){
            // Retain journal if a payload exists, even if verification failed. Never delete uncertain data.
            if(!present(target)&&present(original)){try{Files.deleteIfExists(slot);Files.deleteIfExists(meta(id));}catch(IOException ignored){}}
            throw ex;
        }
    }
    synchronized List<Entry> entries(){
        ArrayList<Entry> list=new ArrayList<>();
        try(DirectoryStream<Path> ds=Files.newDirectoryStream(journal,"*.properties")){
            for(Path f:ds)try{
                Entry e=load(f);if(e.state.equals("RESTORED")||e.state.equals("PURGED"))continue;
                Path target=payload(e),original=Paths.get(e.original);
                if(present(target)){
                    try{exact(e,target);if(present(original)){try{exact(e,original);list.add(e.state("LINKED"));}catch(Exception blocked){list.add(e.state("BLOCKED"));}}else list.add(e.state("MOVED"));}
                    catch(Exception uncertain){list.add(e.state("BLOCKED"));}
                }else if(e.state.equals("PURGING")){save(e.state("PURGED"));}
                else if(e.state.equals("RESTORING")&&present(original)){try{exact(e,original);save(e.state("RESTORED"));}catch(Exception blocked){list.add(e.state("BLOCKED"));}}
                else if(e.state.equals("PENDING")&&present(original)){try{exact(e,original);Files.deleteIfExists(target.getParent());Files.deleteIfExists(f);}catch(Exception blocked){list.add(e.state("BLOCKED"));}}
                else list.add(e.state("BLOCKED"));
            }catch(Exception ignored){}
        }catch(Exception ignored){}
        list.sort((a,b)->Long.compare(b.created,a.created));return list;
    }
    private Entry checkedEntry(Entry supplied)throws IOException{return load(meta(supplied.id));}
    synchronized boolean restore(Entry supplied,CleanerCore.Rules rules)throws Exception{
        Entry e=checkedEntry(supplied);Path original=canonicalOriginal(e,rules),data=payload(e);
        verify(e,data,null);
        if(present(original)){
            // A journalled restore may have linked successfully before a crash. Only resume same identity + hash.
            if(!e.state.equals("RESTORING"))throw new IOException("原文件名已被占用，不会覆盖");
            verify(e,original,null);if(!Files.isSameFile(original,data))throw new IOException("原路径已被占用");
        }else{
            save(e.state("RESTORING"));canonicalOriginal(e,rules);verify(e,data,null);
            try{Files.createLink(original,data);}catch(UnsupportedOperationException ex){throw new IOException("系统不支持无覆盖恢复，隔离内容保留",ex);}
        }
        verify(e,original,null);verify(e,data,null);canonicalOriginal(e,rules);
        if(!Files.isSameFile(original,data))throw new IOException("恢复身份异常，保留隔离内容");
        Files.delete(data);save(e.state("RESTORED"));cleanup(e);return true;
    }
    synchronized boolean purge(Entry supplied,CleanerCore.Rules rules)throws Exception{
        Entry e=checkedEntry(supplied);Path original=canonicalOriginal(e,rules),data=payload(e);
        if(present(original))throw new IOException("原路径已占用或正在恢复，拒绝永久删除");
        verify(e,data,null);save(e.state("PURGING"));canonicalOriginal(e,rules);
        if(present(original))throw new IOException("原路径已变化，拒绝永久删除");
        verify(e,data,null);Files.delete(data);save(e.state("PURGED"));cleanup(e);return true;
    }
    private void cleanup(Entry e){try{Path target=payload(e);if(!present(target)){Files.deleteIfExists(target.getParent());Files.deleteIfExists(meta(e.id));}}catch(Exception ignored){}}
    /** Aggregated local action history; no contents, filenames, or paths. */
    static final class History{
        static final int LIMIT=80;final Path dir,file;
        static final class Record {
            final String action;final int count,failed;final long bytes,time;
            Record(String a,int c,int f,long b,long t){action=a;count=c;failed=f;bytes=b;time=t;}
        }
        History(File root)throws IOException{dir=directory(root.toPath());file=dir.resolve("cleanup-history.tsv");}
        synchronized List<Record> entries(){
            ArrayList<Record> out=new ArrayList<>();
            try{
                if(Files.isSymbolicLink(file)||!Files.isRegularFile(file,NOFOLLOW)||Files.size(file)>64*1024)return out;
                try(BufferedReader r=Files.newBufferedReader(file)){String line;while((line=r.readLine())!=null&&out.size()<LIMIT){String[] p=line.split("\t",-1);if(p.length!=5||!p[0].matches("[a-zA-Z_]{1,24}"))continue;try{Record record=new Record(p[0],Integer.parseInt(p[1]),Integer.parseInt(p[2]),Long.parseLong(p[3]),Long.parseLong(p[4]));if(record.count>=0&&record.failed>=0&&record.bytes>=0&&record.time>0)out.add(record);}catch(NumberFormatException ignored){}}}
            }catch(IOException ignored){}
            return out;
        }
        synchronized void record(String action,int count,int failed,long bytes){
            if(action==null||!action.matches("[a-zA-Z_]{1,24}")||count<0||failed<0||bytes<0)return;
            ArrayList<Record> rows=new ArrayList<>(entries());rows.add(0,new Record(action,count,failed,bytes,System.currentTimeMillis()));
            Path temp=null;try{
                temp=Files.createTempFile(dir,"history-",".part");try(FileOutputStream out=new FileOutputStream(temp.toFile());PrintWriter w=new PrintWriter(out)){for(int i=0;i<rows.size()&&i<LIMIT;i++){Record r=rows.get(i);w.println(r.action+"\t"+r.count+"\t"+r.failed+"\t"+r.bytes+"\t"+r.time);}w.flush();out.getFD().sync();if(w.checkError())throw new IOException("写入历史失败");}
                Files.move(temp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
            }catch(IOException ignored){}finally{if(temp!=null)try{Files.deleteIfExists(temp);}catch(IOException ignored){}}
        }
        synchronized void clear(){try{Files.deleteIfExists(file);}catch(IOException ignored){}}
    }
}
