package com.paperscan.android;

import android.graphics.*;
import java.util.*;

/** Local, conservative paper boundary detection and perspective/rotation correction. */
final class DocumentGeometry {
    private DocumentGeometry(){}
    static float[] full(){return new float[]{0,0,1,0,1,1,0,1};}
    static boolean valid(float[] q){
        if(q==null||q.length!=8)return false;
        float area=0;
        for(int i=0;i<4;i++){
            int a=2*i,b=2*((i+1)%4),c=2*((i+2)%4);
            if(!Float.isFinite(q[a])||!Float.isFinite(q[a+1])||q[a]<0||q[a]>1||q[a+1]<0||q[a+1]>1)return false;
            float dx=q[b]-q[a],dy=q[b+1]-q[a+1];
            if(dx*dx+dy*dy<0.0016f||dx*(q[c+1]-q[b+1])-dy*(q[c]-q[b])<=0.001f)return false;
            area+=q[a]*q[b+1]-q[b]*q[a+1];
        }
        return area>0.12f;
    }
    private static int luma(int c){return (77*Color.red(c)+150*Color.green(c)+29*Color.blue(c))>>8;}
    private static final class Sample{
        final int w,h;final int[] g;
        Sample(Bitmap b,int max){
            float scale=Math.min(1f,(float)max/Math.max(b.getWidth(),b.getHeight()));
            w=Math.max(1,Math.round(b.getWidth()*scale));h=Math.max(1,Math.round(b.getHeight()*scale));
            Bitmap small=Bitmap.createScaledBitmap(b,w,h,true);g=new int[w*h];small.getPixels(g,0,w,0,0,w,h);
            if(small!=b)small.recycle();for(int i=0;i<g.length;i++)g[i]=luma(g[i]);
        }
        int at(int x,int y){return g[y*w+x];}
    }
    // Find the strongest dark-to-light transition near each outside margin,
    // then fit a line by consensus across scanlines. Uncertain boundaries are not cropped.
    private static double[] edge(Sample s,boolean vertical,boolean far){
        int n=vertical?s.w:s.h,m=vertical?s.h:s.w;
        if(n<60||m<60)return null;
        ArrayList<double[]> pts=new ArrayList<>();int total=0;
        int radius=Math.max(2,n/160);
        for(int t=m/5;t<4*m/5;t+=Math.max(1,m/45)){
            total++;int best=0,position=-1;
            for(int d=radius+2;d<Math.min(n*0.35,n-radius-1);d++){
                int p=far?n-1-d:d;int inside=0,outside=0;
                for(int k=1;k<=radius;k++){
                    int a=p+(far?-k:k),b=p+(far?k:-k);
                    inside+=vertical?s.at(a,t):s.at(t,a);outside+=vertical?s.at(b,t):s.at(t,b);
                }
                int score=(inside-outside)/radius;
                if(inside/radius>=120&&score>best){best=score;position=p;}
            }
            if(best>=28)pts.add(new double[]{t,position});
        }
        if(pts.size()<total*0.65)return null;
        double tolerance=Math.max(3,n*0.012),bestA=0,bestB=0;int bestCount=0;
        for(int i=0;i<pts.size();i++)for(int j=i+1;j<pts.size();j++){
            double[] p=pts.get(i),q=pts.get(j);if(q[0]-p[0]<m*0.22)continue;
            double a=(q[1]-p[1])/(q[0]-p[0]);if(Math.abs(a)>0.65)continue;
            double b=p[1]-a*p[0];int count=0;
            for(double[] z:pts)if(Math.abs(z[1]-a*z[0]-b)<tolerance)count++;
            if(count>bestCount){bestCount=count;bestA=a;bestB=b;}
        }
        if(bestCount<total*0.65)return null;
        double sx=0,sy=0,sxx=0,sxy=0;int count=0;
        for(double[] p:pts)if(Math.abs(p[1]-bestA*p[0]-bestB)<tolerance){count++;sx+=p[0];sy+=p[1];sxx+=p[0]*p[0];sxy+=p[0]*p[1];}
        double den=count*sxx-sx*sx;if(den<1)return null;
        double a=(count*sxy-sx*sy)/den,b=(sy-a*sx)/count;
        return new double[]{a,b};
    }
    private static boolean intersect(double[] x,double[] y,float[] q,int i,Sample s){
        double den=1-x[0]*y[0];if(Math.abs(den)<0.15)return false;
        double px=(x[0]*y[1]+x[1])/den,py=y[0]*px+y[1];
        if(px<0||py<0||px>s.w-1||py>s.h-1)return false;
        q[i]=(float)(px/(s.w-1));q[i+1]=(float)(py/(s.h-1));return true;
    }
    static float[] detect(Bitmap bitmap){
        Sample s=new Sample(bitmap,650);
        double[] l=edge(s,true,false),r=edge(s,true,true),t=edge(s,false,false),b=edge(s,false,true);
        if(l==null||r==null||t==null||b==null)return full();
        float[] q=new float[8];
        if(!intersect(l,t,q,0,s)||!intersect(r,t,q,2,s)||!intersect(r,b,q,4,s)||!intersect(l,b,q,6,s)||!valid(q))return full();
        // A margin outside the detected border avoids clipping the paper edge.
        for(int i=0;i<8;i++)q[i]=Math.max(0,Math.min(1,q[i]+(q[i]<(float)0.5?-0.008f:0.008f)));
        return valid(q)?q:full();
    }
    static boolean isFull(float[] q){return Arrays.equals(q,full());}
    private static float distance(float[] p,int a,int b){return (float)Math.hypot(p[a]-p[b],p[a+1]-p[b+1]);}
    static Bitmap crop(Bitmap source,float[] q){
        if(!valid(q)||isFull(q))return source;
        float[] p=q.clone();for(int i=0;i<8;i++)p[i]*=i%2==0?source.getWidth():source.getHeight();
        int w=Math.max(1,Math.round(Math.max(distance(p,0,2),distance(p,6,4))));
        int h=Math.max(1,Math.round(Math.max(distance(p,0,6),distance(p,2,4))));
        float scale=Math.min(1f,4200f/Math.max(w,h));w=Math.max(1,Math.round(w*scale));h=Math.max(1,Math.round(h*scale));
        Matrix m=new Matrix();if(!m.setPolyToPoly(p,0,new float[]{0,0,w,0,w,h,0,h},0,4))throw new IllegalArgumentException("Invalid crop corners");
        Bitmap result=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
        Canvas c=new Canvas(result);c.drawColor(Color.WHITE);c.drawBitmap(source,m,new Paint(Paint.FILTER_BITMAP_FLAG));return result;
    }
    // Score both horizontal and vertical projection profiles of dark local-contrast
    // features. Only rotate when one axis shows a convincing improvement.
    static float angle(Bitmap source){
        Sample s=new Sample(source,520);int max=s.w*s.h;
        int[] xs=new int[max],ys=new int[max];int n=0,marginX=Math.max(3,s.w/15),marginY=Math.max(3,s.h/15);
        for(int y=marginY;y<s.h-marginY;y++)for(int x=marginX;x<s.w-marginX;x++){
            int g=s.at(x,y);if(g<175&&(s.at(x-2,y)+s.at(x+2,y)+s.at(x,y-2)+s.at(x,y+2))/4-g>12){xs[n]=x-s.w/2;ys[n++]=y-s.h/2;}
        }
        if(n<120)return 0;
        int bins=(int)Math.hypot(s.w,s.h)+10,offset=bins/2;
        double[] baseline=score(xs,ys,n,bins,offset,0);double best=1;float bestAngle=0;
        for(int i=-24;i<=24;i++){if(i==0)continue;float a=i*0.5f;double[] z=score(xs,ys,n,bins,offset,a);
            double value=Math.max(z[0]/Math.max(1,baseline[0]),z[1]/Math.max(1,baseline[1]));
            if(value>best){best=value;bestAngle=a;}
        }
        return best>=1.14&&Math.abs(bestAngle)>=0.5f?bestAngle:0;
    }
    private static double[] score(int[] x,int[] y,int n,int bins,int offset,float angle){
        int[] hp=new int[bins],vp=new int[bins];double rad=Math.toRadians(angle),c=Math.cos(rad),s=Math.sin(rad);
        for(int i=0;i<n;i++){int a=offset+(int)Math.round(y[i]*c-x[i]*s),b=offset+(int)Math.round(x[i]*c+y[i]*s);
            if(a>=0&&a<bins)hp[a]++;if(b>=0&&b<bins)vp[b]++;}
        double h=0,v=0;for(int i=0;i<bins;i++){h+=(double)hp[i]*hp[i];v+=(double)vp[i]*vp[i];}
        return new double[]{h,v};
    }
    static Bitmap deskew(Bitmap source){
        float a=angle(source);if(a==0)return source;
        Matrix m=new Matrix();m.setRotate(-a);RectF bounds=new RectF(0,0,source.getWidth(),source.getHeight());m.mapRect(bounds);m.postTranslate(-bounds.left,-bounds.top);
        Bitmap out=Bitmap.createBitmap(Math.max(1,(int)Math.ceil(bounds.width())),Math.max(1,(int)Math.ceil(bounds.height())),Bitmap.Config.ARGB_8888);
        Canvas c=new Canvas(out);c.drawColor(Color.WHITE);c.drawBitmap(source,m,new Paint(Paint.FILTER_BITMAP_FLAG));return out;
    }
}
