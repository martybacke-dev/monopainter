#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
test_classes=$(mktemp -d)
trap 'rm -rf "$test_classes"' EXIT
javac -d "$test_classes" \
  app/src/main/java/io/github/mpdairy/monopaint/{GrayPalette,DotPattern,PaperTexture,TextureLibrary,DrawingGuide,StrokeGuide,ToneDocument,DocumentCodec,PageStore,PagePresets,DrawingBook,BookCodec,DrawingFiles,RecoveryCodec,ToolSettings,ToolLibrary,NotePenProfile,BrushCatalog,BrushSlots,BrushSystemCodec,PaintState,PageToolState,BrushDirection,DryNibTexture,BristleStrands,WetWatercolor,WetWorkBudget,FloodFill,ToneDabs,DrawingStroke,ToolStroke,ShapeStroke,ShapeGeometry,CustomShape,FloatingShape,DirtyRegions,PaintLoad,BrushInk,WatercolorWash,SelectionContour,FloatingSelection,SelectionClipboard}.java \
  app/src/test/java/io/github/mpdairy/monopaint/{LayerChecks,MaskChecks,DocumentChecks,PaperTextureChecks,TextureLibraryChecks,DrawingGuideChecks,ToolChecks,BrushSystemChecks,BookChecks,DrawingFilesChecks,BristleChecks,WetWatercolorChecks,FlatWashChecks,CanvasPaintChecks,GradientFillChecks,AirbrushChecks,EraseChecks,ShapeChecks,FloatingShapeChecks,PaintLoadChecks,CanvasSizeChecks,SelectionChecks}.java
javac -d "$test_classes" app/src/main/java/io/github/mpdairy/monopaint/RotationSuggestion.java app/src/test/java/io/github/mpdairy/monopaint/RotationSuggestionChecks.java
java -cp "$test_classes" io.github.mpdairy.monopaint.RotationSuggestionChecks
java -cp "$test_classes" io.github.mpdairy.monopaint.DocumentChecks
java -cp "$test_classes" io.github.mpdairy.monopaint.PaperTextureChecks
java -cp "$test_classes" io.github.mpdairy.monopaint.TextureLibraryChecks
java -cp "$test_classes" io.github.mpdairy.monopaint.DrawingGuideChecks
java -cp "$test_classes" io.github.mpdairy.monopaint.ToolChecks
java -cp "$test_classes" io.github.mpdairy.monopaint.BrushSystemChecks
java -cp "$test_classes" io.github.mpdairy.monopaint.BristleChecks
java -cp "$test_classes" io.github.mpdairy.monopaint.BookChecks
java -cp "$test_classes" io.github.mpdairy.monopaint.DrawingFilesChecks
java -cp "$test_classes" io.github.mpdairy.monopaint.WetWatercolorChecks
java -cp "$test_classes" io.github.mpdairy.monopaint.FlatWashChecks
java -cp "$test_classes" io.github.mpdairy.monopaint.CanvasPaintChecks

java -cp "$test_classes" io.github.mpdairy.monopaint.LayerChecks
java -cp "$test_classes" io.github.mpdairy.monopaint.MaskChecks
java -cp "$test_classes" io.github.mpdairy.monopaint.GradientFillChecks

java -cp "$test_classes" io.github.mpdairy.monopaint.AirbrushChecks

java -cp "$test_classes" io.github.mpdairy.monopaint.EraseChecks

javac -d "$test_classes" app/src/main/java/io/github/mpdairy/monopaint/CanvasViewport.java app/src/test/java/io/github/mpdairy/monopaint/ViewportChecks.java
java -cp "$test_classes" io.github.mpdairy.monopaint.ViewportChecks

java -cp "$test_classes" io.github.mpdairy.monopaint.ShapeChecks
java -cp "$test_classes" io.github.mpdairy.monopaint.FloatingShapeChecks
java -cp "$test_classes" io.github.mpdairy.monopaint.SelectionChecks

java -cp "$test_classes" io.github.mpdairy.monopaint.PaintLoadChecks

java -cp "$test_classes" io.github.mpdairy.monopaint.CanvasSizeChecks
javac -d "$test_classes" app/src/main/java/io/github/mpdairy/monopaint/ExportSize.java app/src/test/java/io/github/mpdairy/monopaint/ExportSizeChecks.java
java -cp "$test_classes" io.github.mpdairy.monopaint.ExportSizeChecks
javac -d "$test_classes" app/src/main/java/io/github/mpdairy/monopaint/MultiFingerTap.java app/src/test/java/io/github/mpdairy/monopaint/MultiFingerTapChecks.java
java -cp "$test_classes" io.github.mpdairy.monopaint.MultiFingerTapChecks

javac -d "$test_classes" -cp "$test_classes" app/src/main/java/io/github/mpdairy/monopaint/BrushSizeGesture.java app/src/test/java/io/github/mpdairy/monopaint/BrushSizeGestureChecks.java
java -cp "$test_classes" io.github.mpdairy.monopaint.BrushSizeGestureChecks

javac -d "$test_classes" -cp "$test_classes" app/src/main/java/io/github/mpdairy/monopaint/BrushSizeSliders.java app/src/test/java/io/github/mpdairy/monopaint/BrushSizeSlidersChecks.java
java -cp "$test_classes" io.github.mpdairy.monopaint.BrushSizeSlidersChecks

javac -d "$test_classes" app/src/main/java/io/github/mpdairy/monopaint/{EdgeSwipe,CornerSwipe,PageSwipe}.java app/src/test/java/io/github/mpdairy/monopaint/EdgeSwipeChecks.java
java -cp "$test_classes" io.github.mpdairy.monopaint.EdgeSwipeChecks

javac -d "$test_classes" app/src/test/java/io/github/mpdairy/monopaint/DeviceChecks.java
java -cp "$test_classes" io.github.mpdairy.monopaint.DeviceChecks

javac -d "$test_classes" app/src/main/java/io/github/mpdairy/monopaint/TooltipCatalog.java app/src/test/java/io/github/mpdairy/monopaint/TooltipCatalogChecks.java
java -cp "$test_classes" io.github.mpdairy.monopaint.TooltipCatalogChecks

javac -d "$test_classes" -cp "$test_classes" app/src/main/java/io/github/mpdairy/monopaint/{StreamingPdfWriter,ExportNaming}.java app/src/test/java/io/github/mpdairy/monopaint/ExportChecks.java
java -cp "$test_classes" io.github.mpdairy.monopaint.ExportChecks

javac -d "$test_classes" -cp "$test_classes" app/src/main/java/io/github/mpdairy/monopaint/{TimelapsePlan,Mp4Muxer}.java app/src/test/java/io/github/mpdairy/monopaint/TimelapseChecks.java
java -cp "$test_classes" io.github.mpdairy.monopaint.TimelapseChecks

javac -d "$test_classes" -cp "$test_classes" app/src/main/java/io/github/mpdairy/monopaint/{TextSettings,TextPath}.java app/src/test/java/io/github/mpdairy/monopaint/TextChecks.java
java -cp "$test_classes" io.github.mpdairy.monopaint.TextChecks

javac -d "$test_classes" -cp "$test_classes" app/src/main/java/io/github/mpdairy/monopaint/{CustomShape,SnstkCodec,SvgCodec}.java app/src/test/java/io/github/mpdairy/monopaint/CustomShapeChecks.java
java -cp "$test_classes" io.github.mpdairy.monopaint.CustomShapeChecks

javac -d "$test_classes" -cp "$test_classes" app/src/test/java/io/github/mpdairy/monopaint/FeatureGuardChecks.java
java -cp "$test_classes" io.github.mpdairy.monopaint.FeatureGuardChecks
