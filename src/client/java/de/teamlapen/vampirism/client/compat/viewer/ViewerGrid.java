package de.teamlapen.vampirism.client.compat.viewer;

/** Shared 4×4 display geometry matching the existing Forge-aligned JEI grid. */
public final class ViewerGrid {
    private ViewerGrid(){}
    public static int slot(int i,int w,int h,boolean shaped){
        if(!shaped)return i;
        if(w==1)return h==1?5:i*4+1;
        if(h==1)return i+4;
        return i/w*4+i%w;
    }
}
