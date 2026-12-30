package com.xz1.cleanspace;
import java.io.*;import java.security.*;import java.util.*;import java.util.concurrent.atomic.AtomicBoolean;
final class CleanerCore {
 enum Kind {JUNK,EMPTY,APK,LARGE,DUPLICATE,RESIDUAL,RULE}
 enum Type {PHOTO,VIDEO,AUDIO,BOOK,DOC,ARCHIVE,APK,OTHER}
 enum Risk {SAFE,REVIEW,HIGH}
 static final long MB=1024L*1024,DAY=86400000L;static final int LIMIT_NODES=80000,SHALLOW_NODES=12000,SHALLOW_DEPTH=4,DEEP_DEPTH=64;
 static class Node{
  final String id,path,name,identity;final boolean dir,canDelete;final long bytes,modified;
  Node(String i,String p,String n,boolean d,long b,long m,boolean c){this(i,p,n,d,b,m,c,i);}
  Node(String i,String p,String n,boolean d,long b,long m,boolean c,String identity){id=i;path=p;name=n;dir=d;bytes=b;modified=m;canDelete=c;this.identity=identity;}
 }
 interface Source{String label();String key();Node root()throws Exception;List<Node> children(Node n)throws Exception;default List<Node> children(Node n,int limit)throws Exception{List<Node> xs=children(n);return xs.size()>limit?xs.subList(0,limit):xs;}Node stat(Node n)throws Exception;InputStream read(Node n)throws Exception;boolean delete(Node n)throws Exception;}
 static final class Ref{
  final Source source;final Node node;final String sourceKey;
  Ref(Source s,Node n){source=s;node=n;sourceKey=s.key();}
  String key(){return sourceKey+"\n"+node.id;}
 }
 static final class Item{
  final Ref ref;final EnumSet<Kind> kinds=EnumSet.noneOf(Kind.class);Ref keeper;String hash="";boolean keep,protectedItem;
  Item(Ref r){ref=r;protectedItem=hardProtected(r.source.label(),r.sourceKey,r.node.path,r.node.id,r.node.name);}
  Risk risk(){if(kinds.contains(Kind.RESIDUAL))return Risk.HIGH;if(kinds.contains(Kind.APK)||kinds.contains(Kind.LARGE)||kinds.contains(Kind.DUPLICATE)||kinds.contains(Kind.RULE))return Risk.REVIEW;return Risk.SAFE;}
  boolean selectable(){return !kinds.isEmpty()&&!keep&&!protectedItem&&certain(ref.node)&&ref.node.canDelete&&!ref.node.path.isEmpty();}
 }
 static final Set<String> PROTECTED_DIRS=new HashSet<>(Arrays.asList(
 "music","musics","audio","audios","song","songs","lyrics","lyric","audiobooks","audiobook","books","book","ebooks","ebook","novel","novels","reading","reader","library","libraries","calibre","opds",
 "音乐","歌曲","音频","歌词","有声书","电子书","书籍","图书","书库","小说","阅读","阅读器",
 "covers","cover","reader-cache","music-cache","book-cache","sound-cache","audiocache","reader_cache","music_cache","book_cache","sound_cache","stow","koofr","cleanspace-trash","clean-space","com.xz1.cleanspace","曲间","页间","曲间云库","页间云库","soundspace","pagespace","musicvault","bookvault","xz1-reader","xz1-soundspace","xz1-library","xz1-musicvault",
 "com.xz1.reader","com.xz1.soundspace","com.xz1.musicvault","com.xz1.library","com.xz1.bookvault","com.xz1.pagespace"));
 static final Set<String> PROTECTED_EXT=new HashSet<>(Arrays.asList(
 ".txt",".lrc",".krc",".qrc",".cue",".m3u",".m3u8",".pls",".ncm",".qmc",".qmc0",".qmc3",".qmcflac",".qmcogg",".mgg",".mflac",".kgm",".kgma",".kwm",".dsf",".dff",".wv",".ac3",".dts",".amr",".mka",".mid",".midi",".au",".snd",".mp2",".mpa",".mpc",".ra",".tak",".tta",".caf",".spx",
 ".azw4",".kfx",".prc",".pdb",".lit",".chm",".ibooks",".xps",".oxps",".caj",".pso",".umd",".epub3",".fb2z",".fbz",".djv",".cb7",".cbt",".acsm",".mobi8"));
 static String normalized(String path){return (path==null?"":path).replace('\\','/').toLowerCase(Locale.ROOT);}
 // Hidden files/folders and database/provider sidecars are not garbage, even when byte-identical.
 static boolean metadataName(String name){
  if(name==null||name.isEmpty())return false;
  String n=name.toLowerCase(Locale.ROOT).trim();
  if(n.startsWith(".")||n.equals("thumbnails")||n.equals("database_uuid")||n.equals("database-uuid")||n.equals("desktop.ini")||n.equals("thumbs.db")||n.equals("metadata.json")||n.equals("metadata.xml")||n.equals("manifest.json")||n.equals("manifest.xml")||n.equals("media.db")||n.startsWith("thumbdata")||n.startsWith("thumbnaildata"))return true;
  return n.endsWith(".db")||n.endsWith(".sqlite")||n.endsWith(".sqlite3")||n.endsWith(".db-wal")||n.endsWith(".db-shm")||n.endsWith(".db-journal")||n.endsWith(".sqlite-wal")||n.endsWith(".sqlite-shm")||n.endsWith(".sqlite-journal")||n.endsWith(".sqlite3-wal")||n.endsWith(".sqlite3-shm")||n.endsWith(".sqlite3-journal");
 }
 static boolean hardProtected(String... parts){
  for(String raw:parts){String path=normalized(raw).replace("%2f","/").replace("%5c","/").replace("%3a",":");String[] seg=path.replace(':','/').split("/+");
   for(int i=0;i<seg.length;i++){String p=seg[i].trim();if(p.equals("android")&&i+1<seg.length&&(seg[i+1].equals("data")||seg[i+1].equals("obb")))return true;
    if(metadataName(p)||PROTECTED_DIRS.contains(p)||p.startsWith("com.xz1.reader.")||p.startsWith("com.xz1.soundspace.")||p.startsWith("com.xz1.musicvault.")||p.startsWith("com.xz1.library.")||p.startsWith("com.xz1.cleanspace.")||p.startsWith("pagespace-")||p.startsWith("soundspace-")||p.startsWith("页间-")||p.startsWith("曲间-")||p.equals(".pagespace-progress"))return true;
    Type t=type(p);if(t==Type.AUDIO||t==Type.BOOK||PROTECTED_EXT.contains(ext(p)))return true;int dot=p.lastIndexOf('.');if(dot>0){String prefix=p.substring(0,dot);Type old=type(prefix);if(old==Type.AUDIO||old==Type.BOOK||PROTECTED_EXT.contains(ext(prefix)))return true;}
   }
  }return false;
 }
 static boolean certain(Node n){return n!=null&&n.id!=null&&!n.id.isEmpty()&&n.identity!=null&&!n.identity.isEmpty()&&n.path!=null&&n.name!=null&&!n.name.isEmpty()&&n.bytes>=0&&n.modified>0&&n.modified<=System.currentTimeMillis()+DAY;}
 static final class Rules {
  final Set<String> excluded=new HashSet<>(),suffixes=new HashSet<>(),installed;final long large;final boolean duplicates,packagesComplete,deep;
  Rules(String excludes,String rules,long threshold,boolean duplicate,Set<String> packages){this(excludes,rules,threshold,duplicate,packages,false,true);}
  Rules(String excludes,String rules,long threshold,boolean duplicate,Set<String> packages,boolean allPackages,boolean deepScan){large=Math.max(MB,threshold);duplicates=duplicate;deep=deepScan;packagesComplete=allPackages&&packages!=null&&!packages.isEmpty();Set<String> p=new HashSet<>();if(packages!=null)for(String x:packages)if(x!=null)p.add(x.toLowerCase(Locale.ROOT));installed=Collections.unmodifiableSet(p);
   for(String s:(excludes==null?"":excludes).split("[,，;\\n]+"))if(!s.trim().isEmpty())excluded.add(normalized(s.trim()).replaceAll("^/+|/+$",""));
   for(String s:(rules==null?"":rules).split("[,，;\\n]+")){String x=s.trim().toLowerCase(Locale.ROOT);if(x.matches("\\.[a-z0-9][a-z0-9._-]{0,19}")&&!x.equals(".nomedia"))suffixes.add(x);}}
  boolean protectedPath(String scope,String path){if(hardProtected(scope,path))return true;String joined="/"+normalized(scope)+"/"+normalized(path)+"/";String clean=joined.replaceAll("/+","/");for(String x:excluded)if(!x.isEmpty()&&clean.contains("/"+x+"/"))return true;return false;}
  boolean protectedRef(Ref r){Node n=r.node;return hardProtected(r.source.label(),r.sourceKey,n.id,n.path,n.name)||protectedPath(r.source.label(),n.path)||protectedPath(r.sourceKey,n.id)||protectedPath("",n.path)||protectedPath("",n.name);}
  boolean special(String name){return name==null||metadataName(name);}
  boolean cacheDir(String path){for(String p:normalized(path).split("/"))if(Arrays.asList("cache",".cache","caches","tmp","temp",".tmp",".temp","logs","log",".thumbnails","thumbnails").contains(p))return true;return false;}
  boolean recent(Node n,long now,long age){return n.modified<=0||now-n.modified<age;}
  boolean junk(Node n,long now){if(n.dir||special(n.name)||type(n.name)!=Type.OTHER||hardProtected(n.path,n.name,n.id)||!certain(n))return false;String e=ext(n.name);if(Arrays.asList(".tmp",".temp",".part",".crdownload",".download",".partial").contains(e)&&!recent(n,now,DAY))return true;return cacheDir(n.path)&&!recent(n,now,7*DAY)&&(n.bytes==0||Arrays.asList(".log",".tmp",".temp",".bak",".old",".dmp",".trace",".cache",".part").contains(e));}
  boolean residual(Node n){if(n.dir||!packagesComplete||!certain(n)||type(n.name)!=Type.OTHER||special(n.name)||hardProtected(n.path,n.name,n.id))return false;String[] p=normalized(n.path).split("/");for(int i=0;i+2<p.length;i++)if(p[i].equals("android")&&p[i+1].equals("media")){String pkg=p[i+2];return pkg.matches("[a-z][a-z0-9_]*(\\.[a-z0-9_]+){1,}")&&!installed.contains(pkg);}return false;}
  boolean custom(Node n){if(n.dir||special(n.name)||!certain(n)||hardProtected(n.path,n.name,n.id))return false;String name=n.name.toLowerCase(Locale.ROOT);for(String s:suffixes)if(name.endsWith(s))return true;return false;}
 }
 interface Progress{void update(int nodes,String label);}
 static final class Folder{
  final Ref ref;final String parentKey;long bytes;int files;boolean complete=true,protectedFolder=false;
  Folder(Ref r,String parent){ref=r;parentKey=parent;}
 }
 static final class Result{
  final Map<String,Item> items=new LinkedHashMap<>();final EnumMap<Type,Long> totals=new EnumMap<>(Type.class);final Map<Long,List<Ref>> repeated=new HashMap<>();final Map<String,Folder> folders=new LinkedHashMap<>();
  int nodes,files,excluded,errors;long total,hashedBytes;boolean partial,limited;
  Item item(Ref r){Item i=items.get(r.key());if(i==null){i=new Item(r);items.put(r.key(),i);}return i;}
  void add(Ref r,Kind k){item(r).kinds.add(k);}
  void incomplete(String parent){for(String k=parent;k!=null;){Folder f=folders.get(k);if(f==null)break;f.complete=false;k=f.parentKey;}}
  void accumulate(String parent,long bytes){for(String k=parent;k!=null;){Folder f=folders.get(k);if(f==null)break;f.bytes=saturatingAdd(f.bytes,bytes);f.files++;k=f.parentKey;}}
 }
 static long saturatingAdd(long a,long b){return Long.MAX_VALUE-a<b?Long.MAX_VALUE:a+b;}
 static String ext(String name){if(name==null)return "";int i=name.lastIndexOf('.');return i>=0?name.substring(i).toLowerCase(Locale.ROOT):"";}
 static Type type(String name){String e=ext(name);if(Arrays.asList(".jpg",".jpeg",".png",".webp",".bmp",".gif",".heic",".heif",".dng",".raw").contains(e))return Type.PHOTO;if(Arrays.asList(".mp4",".mkv",".avi",".mov",".webm",".3gp",".ts",".m4v",".flv").contains(e))return Type.VIDEO;if(Arrays.asList(".mp3",".flac",".m4a",".aac",".wav",".ogg",".opus",".ape",".alac",".wma",".aiff",".lrc",".cue",".m4b",".oga",".mpga").contains(e))return Type.AUDIO;if(Arrays.asList(".epub",".mobi",".azw",".azw3",".pdf",".djvu",".fb2",".cbz",".cbr").contains(e))return Type.BOOK;if(Arrays.asList(".txt",".doc",".docx",".xls",".xlsx",".ppt",".pptx",".md",".rtf",".odt",".csv",".json",".xml").contains(e))return Type.DOC;if(Arrays.asList(".zip",".7z",".rar",".tar",".gz",".xz").contains(e))return Type.ARCHIVE;if(Arrays.asList(".apk",".apks",".xapk",".apkm").contains(e))return Type.APK;return Type.OTHER;}
 static class Visit{final Ref ref;final String parent;final int depth;Visit(Ref r,String p,int d){ref=r;parent=p;depth=d;}}
 static Result scan(List<Source> sources,Rules rules,AtomicBoolean cancel,Progress progress){
  Result r=new Result();long now=System.currentTimeMillis();Set<String> visited=new HashSet<>();ArrayDeque<Visit> stack=new ArrayDeque<>();
  int nodesLimit=rules.deep?LIMIT_NODES:SHALLOW_NODES,depthLimit=rules.deep?DEEP_DEPTH:SHALLOW_DEPTH;
  for(Source s:sources)try{if(!cancel.get())stack.push(new Visit(new Ref(s,s.root()),null,0));}catch(Exception e){r.errors++;r.partial=true;}
  while(!stack.isEmpty()&&!cancel.get()){
   Visit v=stack.pop();Ref ref=v.ref;Node n=ref.node;
   if(!visited.add(ref.key())){r.incomplete(v.parent);continue;}
   if(r.nodes>=nodesLimit){r.partial=r.limited=true;r.incomplete(v.parent);for(Visit x:stack)r.incomplete(x.parent);break;}r.nodes++;
   if(r.nodes%100==0&&progress!=null)progress.update(r.nodes,"扫描 "+n.name);
   Folder folder=null;if(n.dir){folder=new Folder(ref,v.parent);r.folders.put(ref.key(),folder);}
   if(rules.protectedRef(ref)){r.excluded++;if(folder!=null){folder.complete=false;folder.protectedFolder=true;}r.incomplete(v.parent);continue;}
   if(n.dir){
    if(v.depth>=depthLimit){r.limited=r.partial=true;r.incomplete(ref.key());continue;}
    try{int budget=Math.max(0,nodesLimit-r.nodes-stack.size());List<Node> children=ref.source.children(n,budget+1);if(children==null)throw new IOException("目录不可读");if(children.isEmpty()&&!n.path.isEmpty()&&n.canDelete&&certain(n)&&!rules.special(n.name))r.add(ref,Kind.EMPTY);
     // Keep the traversal stack bounded even when a provider returns a huge directory.
     if(children.size()>budget){r.limited=r.partial=true;r.incomplete(ref.key());}
     for(int i=Math.min(budget,children.size())-1;i>=0;i--){Node child=children.get(i);if(child==null){r.errors++;r.partial=true;r.incomplete(ref.key());continue;}stack.push(new Visit(new Ref(ref.source,child),ref.key(),v.depth+1));}
    }catch(Exception e){r.errors++;r.partial=true;r.incomplete(ref.key());}continue;
   }
   if(n.bytes<0){r.errors++;r.partial=true;r.incomplete(v.parent);continue;}
   r.files++;r.total=saturatingAdd(r.total,n.bytes);r.accumulate(v.parent,n.bytes);Type t=type(n.name);r.totals.put(t,saturatingAdd(r.totals.getOrDefault(t,0L),n.bytes));
   if(n.canDelete&&certain(n)&&!rules.special(n.name)){if(rules.junk(n,now))r.add(ref,Kind.JUNK);if(t==Type.APK)r.add(ref,Kind.APK);if(n.bytes>=rules.large)r.add(ref,Kind.LARGE);if(rules.residual(n))r.add(ref,Kind.RESIDUAL);if(rules.custom(n))r.add(ref,Kind.RULE);}
   if(rules.duplicates&&n.bytes>0&&certain(n)&&!rules.special(n.name))r.repeated.computeIfAbsent(n.bytes,k->new ArrayList<>()).add(ref);
  }
  if(cancel.get()){r.partial=true;for(Folder f:r.folders.values())f.complete=false;}if(rules.duplicates&&!cancel.get())duplicates(r,cancel,progress);r.repeated.clear();return r;
 }
 static String digest(Ref ref,AtomicBoolean cancel)throws Exception{if(cancel.get())throw new IOException("已取消");MessageDigest d=MessageDigest.getInstance("SHA-256");try(InputStream in=ref.source.read(ref.node)){if(in==null)throw new IOException("不可读");byte[] b=new byte[65536];int n;long total=0;while((n=in.read(b))!=-1){if(cancel.get())throw new IOException("已取消");total+=n;if(total>ref.node.bytes)throw new IOException("文件已变化");d.update(b,0,n);}if(total!=ref.node.bytes)throw new IOException("长度变化");}StringBuilder s=new StringBuilder();for(byte x:d.digest()){s.append(Character.forDigit((x>>4)&15,16));s.append(Character.forDigit(x&15,16));}return s.toString();}
 static void duplicates(Result r,AtomicBoolean cancel,Progress p){long limit=6L*1024*MB;int count=0;List<Long> sizes=new ArrayList<>(r.repeated.keySet());sizes.sort(Collections.reverseOrder());for(Long size:sizes){List<Ref> group=r.repeated.get(size);if(group.size()<2)continue;if(cancel.get()){r.partial=true;return;}if(size>(limit-r.hashedBytes)/group.size()){r.partial=true;continue;}Map<String,List<Ref>> hashes=new HashMap<>();for(Ref ref:group){try{if(cancel.get()){r.partial=true;return;}Node fresh=ref.source.stat(ref.node);if(!sameIdentity(ref.node,fresh))throw new IOException("文件已变化");String hash=digest(new Ref(ref.source,fresh),cancel);r.hashedBytes+=ref.node.bytes;if(!sameIdentity(fresh,ref.source.stat(fresh)))throw new IOException("文件已变化");hashes.computeIfAbsent(hash,k->new ArrayList<>()).add(ref);if(p!=null&&++count%15==0)p.update(r.nodes,"核对重复文件 "+count);}catch(Exception e){r.errors++;r.partial=true;}}for(Map.Entry<String,List<Ref>> e:hashes.entrySet()){List<Ref> same=e.getValue();if(same.size()<2)continue;same.sort(Comparator.comparing((Ref x)->x.node.canDelete).thenComparingLong(x->x.node.modified).thenComparing(x->x.node.path));Ref keeper=same.get(0);Item keep=r.item(keeper);keep.kinds.add(Kind.DUPLICATE);keep.keep=true;keep.keeper=keeper;keep.hash=e.getKey();for(int i=1;i<same.size();i++){Item x=r.item(same.get(i));x.kinds.add(Kind.DUPLICATE);x.keeper=keeper;x.hash=e.getKey();}}}}
 static boolean sameIdentity(Node old,Node actual){return certain(old)&&certain(actual)&&old.id.equals(actual.id)&&old.identity.equals(actual.identity)&&old.name.equals(actual.name)&&old.path.equals(actual.path)&&old.dir==actual.dir&&old.bytes==actual.bytes&&old.modified==actual.modified;}
 static boolean unchanged(Node old,Node actual){return sameIdentity(old,actual)&&actual.canDelete;}
 static final class Deleted{int success,fail;long bytes;List<String> problems=new ArrayList<>();Set<String> removed=new HashSet<>();void fail(String p){fail++;if(problems.size()<20)problems.add(p);}}
 static boolean stillEligible(Item item,Ref current,Rules rules)throws Exception{
  Node n=current.node;if(rules.protectedRef(current)||rules.special(n.name)||!certain(n)||n.path.isEmpty()||!n.canDelete)return false;
  if(n.dir)return item.kinds.contains(Kind.EMPTY)&&current.source.children(n,1).isEmpty();
  long now=System.currentTimeMillis();
  return item.kinds.contains(Kind.JUNK)&&rules.junk(n,now)||item.kinds.contains(Kind.APK)&&type(n.name)==Type.APK||item.kinds.contains(Kind.LARGE)&&n.bytes>=rules.large||item.kinds.contains(Kind.RESIDUAL)&&rules.residual(n)||item.kinds.contains(Kind.RULE)&&rules.custom(n)||item.kinds.contains(Kind.DUPLICATE)&&item.keeper!=null&&item.hash.matches("[0-9a-f]{64}");
 }
 static Deleted delete(List<Item> selected,Rules rules,AtomicBoolean cancel,Progress p){
  Deleted d=new Deleted();Set<String> used=new HashSet<>(),chosen=new HashSet<>();for(Item i:selected)chosen.add(i.ref.key());int done=0;
  for(Item item:selected){if(cancel.get())break;Ref ref=item.ref;Node n=ref.node;if(!used.add(ref.key()))continue;
   try{if(!item.selectable()||!ref.sourceKey.equals(ref.source.key())||rules.protectedRef(ref)||rules.special(n.name))throw new IOException("受保护或来源已变化");
    Node actual=ref.source.stat(n);if(!unchanged(n,actual))throw new IOException("文件身份或属性已变化");Ref fresh=new Ref(ref.source,actual);if(!stillEligible(item,fresh,rules))throw new IOException("不再符合所选清理条件");
    if(item.keeper!=null&&!item.hash.isEmpty()){
     if(chosen.contains(item.keeper.key())||!item.keeper.sourceKey.equals(item.keeper.source.key()))throw new IOException("保留副本也被选中或来源变化");
     Node kept=item.keeper.source.stat(item.keeper.node);if(!sameIdentity(item.keeper.node,kept)||kept.dir||kept.bytes!=n.bytes||!item.hash.equals(digest(new Ref(item.keeper.source,kept),cancel))||!item.hash.equals(digest(fresh,cancel))||!sameIdentity(kept,item.keeper.source.stat(kept)))throw new IOException("重复副本已变化");
    }
    if(cancel.get())break;Node latest=ref.source.stat(actual);if(!unchanged(actual,latest)||!stillEligible(item,new Ref(ref.source,latest),rules))throw new IOException("执行前文件状态已变化");
    if(cancel.get())break;if(!ref.source.delete(latest))throw new IOException("系统未确认删除");d.success++;d.removed.add(ref.key());if(!n.dir)d.bytes=saturatingAdd(d.bytes,n.bytes);
   }catch(Exception e){d.fail(n.path+" · "+(e.getMessage()==null?"无法删除":e.getMessage()));}if(p!=null)p.update(++done,"清理 "+done+"/"+selected.size());
  }return d;
 }
 static String bytes(long n){if(n>=1024L*MB)return String.format(Locale.ROOT,"%.2f GB",n/(1024d*MB));if(n>=MB)return String.format(Locale.ROOT,"%.1f MB",n/(double)MB);if(n>=1024)return String.format(Locale.ROOT,"%.1f KB",n/1024d);return n+" B";}
}
