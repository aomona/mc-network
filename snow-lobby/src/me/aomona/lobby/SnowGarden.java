package me.aomona.lobby;

final class SnowGarden {
    interface Blocks { void put(int x,int y,int z,String material); }

    static void build(Blocks b) {
        for (int sx : new int[]{-1,1}) for (int sz : new int[]{-1,1}) {
            spruce(b,26*sx,25*sz,11);
            spruce(b,22*sx,28*sz,7);
            spruce(b,9*sx,26*sz,8);
            spruce(b,26*sx,9*sz,6);
            for (int i : new int[]{8,16,25}) {
                lamp(b,5*sx,i*sz);
                lamp(b,i*sx,5*sz);
            }
        }
        for(int x=-7;x<=7;x++) for(int z=-6;z<=6;z++) {
            int r=x*x+2*z*z;
            if(r<=46) b.put(x+15,64,z+15,r>34?"PACKED_ICE":(x+z)%5==0?"BLUE_ICE":"ICE");
        }
        cabin(b);
        snowman(b,-13,-13);
        for(int i=0;i<3;i++) {
            int x=11+i*4, z=-12-i*2;
            spruce(b,x,z,7+i*2);
            for(int a=0;a<2;a++) for(int c=0;c<2;c++)
                b.put(x+a,65,z+c+3,a==c?"GOLD_BLOCK":i==1?"CYAN_CONCRETE":"RED_CONCRETE");
        }
    }
    static void lamp(Blocks b,int x,int z) {
        b.put(x,65,z,"POLISHED_ANDESITE");
        for(int y=66;y<=68;y++) b.put(x,y,z,"SPRUCE_FENCE");
        b.put(x,69,z,"OCHRE_FROGLIGHT");
        b.put(x,70,z,"DARK_OAK_SLAB");
    }
    static void spruce(Blocks b,int x,int z,int h) {
        for(int i=1;i<h;i++) b.put(x,64+i,z,"SPRUCE_LOG");
        for(int i=3;i<=h;i++) {
            int radius=i==h?0:1+((h-i)%3==2?1:0);
            for(int a=-radius;a<=radius;a++) for(int c=-radius;c<=radius;c++) {
                if(a*a+c*c>radius*radius+1 || (a==0 && c==0 && i<h)) continue;
                b.put(x+a,64+i,z+c,"SPRUCE_LEAVES");
                if(i==h || radius==2 && (Math.abs(a)==2 || Math.abs(c)==2))
                    b.put(x+a,65+i,z+c,"SNOW");
            }
        }
    }
    static void snowman(Blocks b,int x,int z) {
        for(int y=0;y<9;y++) {
            int radius=new int[]{2,3,3,2,2,1,2,2,2}[y];
            for(int a=-radius;a<=radius;a++) for(int c=-radius;c<=radius;c++)
                if(a*a+c*c<=radius*radius+1) b.put(x+a,65+y,z+c,y==5?"RED_WOOL":"SNOW_BLOCK");
        }
        for(int i : new int[]{-1,1}) {
            b.put(x+i,73,z+2,"BLACK_CONCRETE");
            for(int j=0;j<3;j++) b.put(x+i*(3+j),69+j,z,"SPRUCE_LOG");
        }
        b.put(x,72,z+3,"ORANGE_CONCRETE");
        for(int h=0;h<3;h++) for(int a=-3;a<=3;a++) for(int c=-3;c<=3;c++)
            if(a*a+c*c<=(h==0?10:5)) b.put(x+a,74+h,z+c,h==1?"CYAN_WOOL":"BLACK_WOOL");
        b.put(x,68,z+2,"COAL_BLOCK");
        b.put(x,66,z+3,"COAL_BLOCK");
    }
    static void cabin(Blocks b) {
        for(int x=-5;x<=5;x++) for(int z=-4;z<=4;z++) {
            int px=x-15, pz=z+15;
            b.put(px,64,pz,"DARK_OAK_PLANKS");
            for(int y=1;y<=8-Math.abs(x);y++) {
                if(Math.abs(x)!=5 && Math.abs(z)!=4) continue;
                if(x==0 && z==-4 && y<4) continue;
                String wall=Math.abs(x)==5 && Math.abs(z)==4?"SPRUCE_LOG":"SPRUCE_PLANKS";
                if((Math.abs(x)==3 || Math.abs(z)==2) && (y==2 || y==3)) wall="OCHRE_FROGLIGHT";
                b.put(px,64+y,pz,wall);
            }
        }
        for(int x=-6;x<=6;x++) for(int z=-5;z<=5;z++) {
            int y=73-Math.min(5,Math.abs(x));
            b.put(x-15,y,z+15,"DARK_OAK_PLANKS");
            b.put(x-15,y+1,z+15,"SNOW_BLOCK");
        }
        for(int y=70;y<=75;y++) b.put(-18,y,17,"BRICKS");
        b.put(-15,69,15,"SHROOMLIGHT");
    }
}
