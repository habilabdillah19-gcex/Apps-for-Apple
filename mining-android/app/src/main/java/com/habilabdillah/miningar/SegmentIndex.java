package com.habilabdillah.miningar;

import java.util.Arrays;

/** Packed, immutable XY bounding-volume hierarchy; exact source offsets are preserved.
 * Leaf tests are inclusive; long segments are not replicated across grid cells. */
final class SegmentIndex {
    private static final int LEAF=16;
    final double[] xyz;
    final int[] ids;
    final Node root;
    static final class Node {
        double e0=Double.POSITIVE_INFINITY,n0=e0,e1=Double.NEGATIVE_INFINITY,n1=e1;
        int start,end;
        Node left,right;
        boolean intersects(double a,double b,double c,double d){return e0<=c&&e1>=a&&n0<=d&&n1>=b;}
    }
    SegmentIndex(double[] xyz){
        this.xyz=xyz;ids=new int[xyz.length/6];
        for(int i=0;i<ids.length;i++)ids[i]=i;
        root=ids.length==0?null:build(0,ids.length);
    }
    double center(int id, int axis){int i=id*6+axis;return xyz[i]*.5+xyz[i+3]*.5;}
    Node build(int lo,int hi){
        Node node=new Node();node.start=lo;node.end=hi;
        for(int j=lo;j<hi;j++){
            int i=ids[j]*6;node.e0=Math.min(node.e0,Math.min(xyz[i],xyz[i+3]));node.e1=Math.max(node.e1,Math.max(xyz[i],xyz[i+3]));
            node.n0=Math.min(node.n0,Math.min(xyz[i+1],xyz[i+4]));node.n1=Math.max(node.n1,Math.max(xyz[i+1],xyz[i+4]));
        }
        if(hi-lo>LEAF){
            int middle=(lo+hi)>>>1,axis=node.e1-node.e0>=node.n1-node.n0?0:1;
            split(lo,hi-1,middle,axis);
            node.left=build(lo,middle);node.right=build(middle,hi);
        }
        return node;
    }
    void split(int l,int r,int target,int axis){
        while(l<r){
            double pivot=center(ids[(l+r)>>>1],axis);int i=l,j=r;
            while(i<=j){
                while(center(ids[i],axis)<pivot)i++;
                while(center(ids[j],axis)>pivot)j--;
                if(i<=j){int tmp=ids[i];ids[i++]=ids[j];ids[j--]=tmp;}
            }
            if(target<=j)r=j;else if(target>=i)l=i;else return;
        }
    }
    int query(double a,double b,double c,double d,int[] out){
        if(out.length<ids.length)throw new IllegalArgumentException("Buffer query terlalu kecil");
        if(a>c||b>d||root==null)return 0;
        int count=visit(root,a,b,c,d,out,0);
        // Retain rendering order and deterministic pick ties.
        Arrays.sort(out,0,count);return count;
    }
    int visit(Node node,double a,double b,double c,double d,int[] out,int count){
        if(!node.intersects(a,b,c,d))return count;
        if(node.left!=null){count=visit(node.left,a,b,c,d,out,count);return visit(node.right,a,b,c,d,out,count);}
        for(int j=node.start;j<node.end;j++){
            int i=ids[j]*6;
            if(Math.min(xyz[i],xyz[i+3])<=c&&Math.max(xyz[i],xyz[i+3])>=a&&Math.min(xyz[i+1],xyz[i+4])<=d&&Math.max(xyz[i+1],xyz[i+4])>=b)out[count++]=i;
        }
        return count;
    }
}
