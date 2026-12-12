package cn.goodsilk.zzdoa;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import java.io.*;

/** Test APK runs in its own process. Serves bundled synthetic content only. */
public class ShareFixtureProvider extends ContentProvider {
 public boolean onCreate() { return true; }
 public String getType(Uri uri) { return "application/vnd.openxmlformats-officedocument.wordprocessingml.document"; }
 public Cursor query(Uri uri,String[] projection,String selection,String[] args,String order) {
  String[] columns=projection!=null?projection:new String[]{OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE};
  MatrixCursor result=new MatrixCursor(columns); Object[] values=new Object[columns.length];
  for(int i=0;i<columns.length;i++) {
   if(OpenableColumns.DISPLAY_NAME.equals(columns[i]))values[i]="分享验收-"+uri.getLastPathSegment()+".docx";
   else if(OpenableColumns.SIZE.equals(columns[i]))values[i]=payload(uri).length();
  }
  result.addRow(values);return result;
 }
 private File payload(Uri uri) {
  String key=uri.getLastPathSegment();
  if(!"one".equals(key)&&!"two".equals(key)&&!"empty".equals(key))throw new IllegalArgumentException();
  File file=new File(getContext().getCacheDir(),"share-fixture-"+key+".docx");
  try {
   if(!file.exists())try(OutputStream out=new FileOutputStream(file)) {
    if(!"empty".equals(key))try(InputStream in=getContext().getAssets().open("incoming-share.docx")) {
     byte[] bytes=new byte[8192];int n;while((n=in.read(bytes))!=-1)out.write(bytes,0,n);
    }
   }
  } catch(IOException e){throw new IllegalStateException(e);}
  return file;
 }
 public ParcelFileDescriptor openFile(Uri uri,String mode)throws FileNotFoundException {
  if(!"r".equals(mode))throw new IllegalArgumentException();
  return ParcelFileDescriptor.open(payload(uri),ParcelFileDescriptor.MODE_READ_ONLY);
 }
 public Uri insert(Uri uri,ContentValues values){throw new UnsupportedOperationException();}
 public int update(Uri uri,ContentValues values,String selection,String[] args){throw new UnsupportedOperationException();}
 public int delete(Uri uri,String selection,String[] args){throw new UnsupportedOperationException();}
}
