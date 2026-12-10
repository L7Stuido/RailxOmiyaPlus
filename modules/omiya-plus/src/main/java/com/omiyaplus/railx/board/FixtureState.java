package com.omiyaplus.railx.board;
import net.neoforged.neoforge.client.model.data.ModelProperty;
public record FixtureState(int heading,int width, BoardDesign.Mount mount,Fixture.Placement placement,boolean open,boolean editing){
    public FixtureState(int heading,int width,BoardDesign.Mount mount,Fixture.Placement p,boolean open){this(heading,width,mount,p,open,false);}
    public static final ModelProperty<FixtureState> PROPERTY=new ModelProperty<>();
}