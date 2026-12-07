import 'package:flutter/foundation.dart';
import 'package:flutter/services.dart';

import 'src/errors/error_code.dart';
import 'src/errors/file_operations_exception.dart';
import 'src/models/camera_facing.dart';
import 'src/models/directory_result.dart';
import 'src/models/file_type.dart';
import 'src/models/gallery_media_type.dart';
import 'src/models/gallery_permission_status.dart';
import 'src/models/lost_capture_result.dart';
import 'src/models/media_picker_options.dart';
import 'src/models/platform_file.dart';
import 'src/models/save_file_result.dart';
import 'src/models/save_to_gallery_result.dart';
import 'xue_hua_file_operations_platform_interface.dart';

/// MethodChannel implementation of [XueHuaFileOperationsPlatform].
class MethodChannelXueHuaFileOperations extends XueHuaFileOperationsPlatform {
  @visibleForTesting
  final methodChannel = const MethodChannel('xue_hua_file_operations');

  Map<String, Object?> _pickArgs({
    required bool withData,
    String? dialogTitle,
    required FileType type,
    List<String>? allowedExtensions,
    List<String>? allowedMimeTypes,
    int? maxFiles,
    MediaPickerOptions? mediaPickerOptions,
  }) {
    return <String, Object?>{
      'withData': withData,
      'dialogTitle': ?dialogTitle,
      'type': type.wireName,
      'allowedExtensions': ?allowedExtensions,
      'allowedMimeTypes': ?allowedMimeTypes,
      'maxFiles': ?maxFiles,
      if (mediaPickerOptions != null)
        'mediaPickerOptions': mediaPickerOptions.toMap(),
    };
  }

  Future<T?> _invoke<T>(String method, [Map<String, Object?>? args]) async {
    try {
      return await methodChannel.invokeMethod<T>(method, args);
    } on PlatformException catch (e) {
      throw FileOperationsException(
        ErrorCode.fromCode(e.code),
        message: e.message ?? e.code,
        details: e.details,
      );
    }
  }

  @override
  Future<PlatformFile?> pickFile({
    bool withData = false,
    String? dialogTitle,
    FileType type = FileType.any,
    List<String>? allowedExtensions,
    List<String>? allowedMimeTypes,
    MediaPickerOptions? mediaPickerOptions,
  }) async {
    final result = await _invoke<Map<Object?, Object?>>(
      'pickFile',
      _pickArgs(
        withData: withData,
        dialogTitle: dialogTitle,
        type: type,
        allowedExtensions: allowedExtensions,
        allowedMimeTypes: allowedMimeTypes,
        mediaPickerOptions: mediaPickerOptions,
      ),
    );
    if (result == null) return null;
    final file = result['file'];
    if (file is! Map) return null;
    return PlatformFile.fromMap(Map<Object?, Object?>.from(file));
  }

  @override
  Future<List<PlatformFile>?> pickFiles({
    int? maxFiles,
    bool withData = false,
    String? dialogTitle,
    FileType type = FileType.any,
    List<String>? allowedExtensions,
    List<String>? allowedMimeTypes,
    MediaPickerOptions? mediaPickerOptions,
  }) async {
    final result = await _invoke<Map<Object?, Object?>>(
      'pickFiles',
      _pickArgs(
        withData: withData,
        dialogTitle: dialogTitle,
        type: type,
        allowedExtensions: allowedExtensions,
        allowedMimeTypes: allowedMimeTypes,
        maxFiles: maxFiles,
        mediaPickerOptions: mediaPickerOptions,
      ),
    );
    if (result == null) return null;
    final files = result['files'];
    if (files is! List) return null;
    return files
        .whereType<Map>()
        .map((e) => PlatformFile.fromMap(Map<Object?, Object?>.from(e)))
        .toList();
  }

  Future<PlatformFile?> _invokeCapture(
    String method,
    Map<String, Object?> args,
  ) async {
    final result = await _invoke<Map<Object?, Object?>>(method, args);
    if (result == null) return null;
    final file = result['file'];
    if (file is! Map) return null;
    return PlatformFile.fromMap(Map<Object?, Object?>.from(file));
  }

  @override
  Future<PlatformFile?> capturePhoto({
    CameraFacing preferredCamera = CameraFacing.rear,
    double? maxWidth,
    double? maxHeight,
    int? imageQuality,
    bool withData = false,
  }) {
    return _invokeCapture('capturePhoto', <String, Object?>{
      'withData': withData,
      'preferredCamera': preferredCamera.wireName,
      'maxWidth': ?maxWidth,
      'maxHeight': ?maxHeight,
      'imageQuality': ?imageQuality,
    });
  }

  @override
  Future<PlatformFile?> captureVideo({
    CameraFacing preferredCamera = CameraFacing.rear,
    Duration? maxDuration,
    bool withData = false,
  }) {
    final int? maxDurationSeconds =
        maxDuration != null && maxDuration > Duration.zero
        ? (maxDuration.inMicroseconds + 999999) ~/ 1000000
        : null;
    return _invokeCapture('captureVideo', <String, Object?>{
      'withData': withData,
      'preferredCamera': preferredCamera.wireName,
      'maxDurationSeconds': ?maxDurationSeconds,
    });
  }

  @override
  Future<LostCaptureResult> retrieveLostCapture() async {
    final result = await _invoke<Map<Object?, Object?>>('retrieveLostCapture');
    if (result == null) return LostCaptureResult.empty;
    return LostCaptureResult.fromMap(result);
  }

  @override
  Future<DirectoryResult?> pickDirectory({String? dialogTitle}) async {
    final result = await _invoke<Map<Object?, Object?>>(
      'pickDirectory',
      <String, Object?>{'dialogTitle': ?dialogTitle},
    );
    if (result == null) return null;
    return DirectoryResult.fromMap(result);
  }

  @override
  Future<SaveFileResult?> saveFile({
    required String fileName,
    Uint8List? bytes,
    String? sourcePath,
    List<String>? allowedExtensions,
    String? dialogTitle,
  }) async {
    final result =
        await _invoke<Map<Object?, Object?>>('saveFile', <String, Object?>{
          'fileName': fileName,
          'bytes': ?bytes,
          'sourcePath': ?sourcePath,
          'allowedExtensions': ?allowedExtensions,
          'dialogTitle': ?dialogTitle,
        });
    if (result == null) return null;
    return SaveFileResult.fromMap(result);
  }

  @override
  Future<SaveToGalleryResult> saveToGallery({
    required String fileName,
    Uint8List? bytes,
    String? sourcePath,
    required GalleryMediaType type,
    String? albumName,
  }) async {
    final result =
        await _invoke<Map<Object?, Object?>>('saveToGallery', <String, Object?>{
          'fileName': fileName,
          'bytes': ?bytes,
          'sourcePath': ?sourcePath,
          'type': type.wireName,
          'albumName': ?albumName,
        });
    if (result == null) {
      throw FileOperationsException(
        ErrorCode.unknown,
        message: 'saveToGallery returned no result',
      );
    }
    return SaveToGalleryResult.fromMap(result);
  }

  Future<GalleryPermissionStatus> _galleryPermission(
    String method, {
    required bool forAlbum,
  }) async {
    final raw = await _invoke<String>(method, <String, Object?>{
      'forAlbum': forAlbum,
    });
    return GalleryPermissionStatus.fromWireName(raw);
  }

  @override
  Future<GalleryPermissionStatus> galleryPermissionStatus({
    bool forAlbum = false,
  }) {
    return _galleryPermission('galleryPermissionStatus', forAlbum: forAlbum);
  }

  @override
  Future<GalleryPermissionStatus> requestGalleryPermission({
    bool forAlbum = false,
  }) {
    return _galleryPermission('requestGalleryPermission', forAlbum: forAlbum);
  }

  @override
  Future<void> openFile({String? path, String? identifier}) async {
    await _invoke<bool>('openFile', <String, Object?>{
      'path': ?path,
      'identifier': ?identifier,
    });
  }

  @override
  Future<void> openAppSettings() async {
    await _invoke<bool>('openAppSettings');
  }
}
