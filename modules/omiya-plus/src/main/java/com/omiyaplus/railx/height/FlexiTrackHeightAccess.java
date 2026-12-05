package com.omiyaplus.railx.height;

/** Persistent pose state attached to each RailX flexible track block entity. */
public interface FlexiTrackHeightAccess {
	double railxOmiyaPlus$getHeight();

	void railxOmiyaPlus$setHeight(double height);

	double railxOmiyaPlus$getOffsetX();

	void railxOmiyaPlus$setOffsetX(double offsetX);

	double railxOmiyaPlus$getOffsetZ();

	void railxOmiyaPlus$setOffsetZ(double offsetZ);

	boolean railxOmiyaPlus$needsLegacyGraphCleanup();

	void railxOmiyaPlus$setNeedsLegacyGraphCleanup(boolean value);
}
