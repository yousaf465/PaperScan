package com.paperscan.android;

import android.content.Context;
import android.graphics.*;
import android.view.*;

/** Four independent handles, normalized image coordinates, convex-crop constraint. */
final class CropEditorView extends View {
    private final Bitmap source;private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
    private final RectF frame=new RectF();private float[] corners;private int active=-1;
    CropEditorView(Context context,Bitmap source,float[] q){super(context);this.source=source;corners=q.clone();setContentDescription("Document crop. Drag any of the four corners to adjust.");setLayerType(View.LAYER_TYPE_SOFTWARE,null);}
    float[] selection(){return corners.clone();}
    void selection(float[] q){if(DocumentGeometry.valid(q)){corners=q.clone();invalidate();}}
    private float dp(float n){return n*getResources().getDisplayMetrics().density;}
    private float x(int i){return frame.left+corners[i*2]*frame.width();}
    private float y(int i){return frame.top+corners[i*2+1]*frame.height();}
    @Override protected void onDraw(Canvas c){
        super.onDraw(c);float pad=dp(18);float scale=Math.min((getWidth()-2*pad)/source.getWidth(),(getHeight()-2*pad)/source.getHeight());if(scale<=0)return;
        float w=source.getWidth()*scale,h=source.getHeight()*scale;frame.set((getWidth()-w)/2,(getHeight()-h)/2,(getWidth()+w)/2,(getHeight()+h)/2);
        c.drawColor(0xff192e4c);paint.setStyle(Paint.Style.FILL);paint.setColor(Color.WHITE);c.drawBitmap(source,null,frame,paint);
        Path q=new Path();q.moveTo(x(0),y(0));for(int i=1;i<4;i++)q.lineTo(x(i),y(i));q.close();
        Path shade=new Path();shade.addRect(frame,Path.Direction.CW);shade.addPath(q);shade.setFillType(Path.FillType.EVEN_ODD);paint.setColor(0x99000000);c.drawPath(shade,paint);
        paint.setColor(0xff30d6a1);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(dp(2));c.drawPath(q,paint);
        paint.setStyle(Paint.Style.FILL);for(int i=0;i<4;i++){paint.setColor(Color.WHITE);c.drawCircle(x(i),y(i),dp(10),paint);paint.setColor(0xff126758);c.drawCircle(x(i),y(i),dp(7),paint);}
    }
    @Override public boolean onTouchEvent(MotionEvent e){
        if(frame.isEmpty())return false;
        switch(e.getActionMasked()){
            case MotionEvent.ACTION_DOWN:
                float min=dp(38)*dp(38);active=-1;for(int i=0;i<4;i++){float dx=e.getX()-x(i),dy=e.getY()-y(i),d=dx*dx+dy*dy;if(d<min){active=i;min=d;}}
                if(active<0)return false;getParent().requestDisallowInterceptTouchEvent(true);return true;
            case MotionEvent.ACTION_MOVE:
                if(active<0)return false;float[] q=corners.clone();
                q[active*2]=Math.max(0,Math.min(1,(e.getX()-frame.left)/frame.width()));q[active*2+1]=Math.max(0,Math.min(1,(e.getY()-frame.top)/frame.height()));
                if(DocumentGeometry.valid(q)){corners=q;invalidate();}return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:active=-1;getParent().requestDisallowInterceptTouchEvent(false);performClick();return true;
        }return true;
    }
    @Override public boolean performClick(){super.performClick();return true;}
}
