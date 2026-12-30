package com.xz1.cleanspace;
import java.io.*;import java.util.*;
final class DirectSource implements CleanerCore.Source{
 final File root;final String rootPath,name;DirectSource(File folder,String label)throws IOException{root=folder.getCanonicalFile();if(!root.isDirectory())throw new IOException("无法读取目录");rootPath=root.getPath();name=label;}
 public String key(){return "file:"+rootPath;}public String label(){return name;}
 File checked(String id)throws IOException{File f=new File(id).getAbsoluteFile();String canon=f.getCanonicalPath();if(!canon.equals(rootPath)&&!canon.startsWith(rootPath+File.separator))throw new IOException("超出扫描目录");if(!canon.equals(f.getPath()))throw new IOException("不处理符号链接");return f;}
 CleanerCore.Node node(File f)throws IOException{f=checked(f.getAbsolutePath());if(!f.exists()||!f.isDirectory()&&!f.isFile())throw new IOException("文件不存在");String path=f.getPath().equals(rootPath)?"":f.getPath().substring(rootPath.length()+1).replace(File.separatorChar,'/');boolean dir=f.isDirectory();return new CleanerCore.Node(f.getPath(),path,f.getName(),dir,dir?0:f.length(),f.lastModified(),!path.isEmpty()&&f.canWrite());}
 public CleanerCore.Node root()throws IOException{return node(root);}public CleanerCore.Node stat(CleanerCore.Node n)throws IOException{return node(checked(n.id));}
 public List<CleanerCore.Node> children(CleanerCore.Node n)throws IOException{File dir=checked(n.id);if(!dir.isDirectory())throw new IOException("不是目录");File[] files=dir.listFiles();if(files==null)throw new IOException("目录不可读");List<CleanerCore.Node> rows=new ArrayList<>();for(File f:files)try{rows.add(node(f));}catch(IOException e){rows.add(new CleanerCore.Node(f.getAbsolutePath(),n.path+"/"+f.getName(),f.getName(),false,-1,-1,false));}return rows;}
 public InputStream read(CleanerCore.Node n)throws IOException{File f=checked(n.id);if(!f.isFile())throw new IOException("不是文件");return new FileInputStream(f);}
 public boolean delete(CleanerCore.Node n)throws IOException{File f=checked(n.id);if(f.equals(root)||!CleanerCore.unchanged(n,node(f)))return false;if(f.isDirectory()){String[] list=f.list();if(list==null||list.length!=0)return false;}return f.delete();}
}
