import AVFoundation
import UIKit

/// Collection view cell rendering a live rear-camera preview in the top-left
/// 1x2 grid slot. All AVCaptureSession state and lifecycle calls run strictly
/// on `sessionQueue` to avoid data races and main-thread stalls.
internal final class CameraPreviewCell: UICollectionViewCell {
    static let reuseId = "XueHuaCameraPreviewCell"

    private let sessionQueue = DispatchQueue(label: "com.kurban.xue_hua_file_operations.camera_tile")
    // Accessed strictly on `sessionQueue`.
    private var captureSession: AVCaptureSession?
    private var isStopped = false

    // Accessed strictly on main thread.
    private var previewLayer: AVCaptureVideoPreviewLayer?

    private let fallbackStack = UIStackView()
    private let fallbackIcon = UIImageView()
    private let fallbackLabel = UILabel()
    private let cornerBadge = UIView()
    private let cornerIcon = UIImageView()

    override init(frame: CGRect) {
        super.init(frame: frame)
        contentView.backgroundColor = UIColor(red: 0.13, green: 0.14, blue: 0.15, alpha: 1.0)
        contentView.clipsToBounds = true
        setupViews()
    }

    @available(*, unavailable)
    required init?(coder _: NSCoder) {
        fatalError("init(coder:) has not been implemented")
    }

    private func setupViews() {
        fallbackStack.axis = .vertical
        fallbackStack.alignment = .center
        fallbackStack.spacing = 6
        fallbackStack.translatesAutoresizingMaskIntoConstraints = false

        let iconConfig = UIImage.SymbolConfiguration(pointSize: 28, weight: .medium)
        fallbackIcon.image = UIImage(systemName: "camera.fill", withConfiguration: iconConfig)
        fallbackIcon.tintColor = .white
        fallbackStack.addArrangedSubview(fallbackIcon)

        fallbackLabel.font = .systemFont(ofSize: 13, weight: .medium)
        fallbackLabel.textColor = .white
        fallbackStack.addArrangedSubview(fallbackLabel)

        contentView.addSubview(fallbackStack)
        NSLayoutConstraint.activate([
            fallbackStack.centerXAnchor.constraint(equalTo: contentView.centerXAnchor),
            fallbackStack.centerYAnchor.constraint(equalTo: contentView.centerYAnchor),
        ])

        cornerBadge.backgroundColor = UIColor.black.withAlphaComponent(0.35)
        cornerBadge.layer.cornerRadius = 16
        cornerBadge.translatesAutoresizingMaskIntoConstraints = false
        cornerBadge.isHidden = true
        contentView.addSubview(cornerBadge)

        let badgeConfig = UIImage.SymbolConfiguration(pointSize: 15, weight: .semibold)
        cornerIcon.image = UIImage(systemName: "camera.fill", withConfiguration: badgeConfig)
        cornerIcon.tintColor = .white
        cornerIcon.translatesAutoresizingMaskIntoConstraints = false
        cornerBadge.addSubview(cornerIcon)

        NSLayoutConstraint.activate([
            cornerBadge.topAnchor.constraint(equalTo: contentView.topAnchor, constant: 8),
            cornerBadge.trailingAnchor.constraint(equalTo: contentView.trailingAnchor, constant: -8),
            cornerBadge.widthAnchor.constraint(equalToConstant: 32),
            cornerBadge.heightAnchor.constraint(equalToConstant: 32),
            cornerIcon.centerXAnchor.constraint(equalTo: cornerBadge.centerXAnchor),
            cornerIcon.centerYAnchor.constraint(equalTo: cornerBadge.centerYAnchor),
        ])
    }

    override func layoutSubviews() {
        super.layoutSubviews()
        previewLayer?.frame = contentView.bounds
    }

    override func prepareForReuse() {
        super.prepareForReuse()
        stopSession()
    }

    func configure(cameraLabel: String) {
        fallbackLabel.text = cameraLabel
        guard AVCaptureDevice.authorizationStatus(for: .video) == .authorized else {
            showFallback()
            return
        }
        startLiveSessionIfNeeded()
    }

    private func showFallback() {
        fallbackStack.isHidden = false
        cornerBadge.isHidden = true
    }

    private func attachPreviewLayerIfNeeded(for session: AVCaptureSession) {
        if previewLayer?.session !== session {
            previewLayer?.removeFromSuperlayer()
            let layer = AVCaptureVideoPreviewLayer(session: session)
            layer.videoGravity = .resizeAspectFill
            layer.frame = contentView.bounds
            contentView.layer.insertSublayer(layer, at: 0)
            previewLayer = layer
        } else {
            previewLayer?.frame = contentView.bounds
        }
        fallbackStack.isHidden = true
        cornerBadge.isHidden = false
    }

    private func startLiveSessionIfNeeded() {
        sessionQueue.async { [weak self] in
            guard let self = self else { return }
            self.isStopped = false
            if let session = self.captureSession {
                DispatchQueue.main.async { [weak self] in
                    self?.attachPreviewLayerIfNeeded(for: session)
                }
                if !session.isRunning {
                    session.startRunning()
                }
                return
            }

            guard let device = AVCaptureDevice.default(.builtInWideAngleCamera, for: .video, position: .back)
                ?? AVCaptureDevice.default(for: .video),
                let input = try? AVCaptureDeviceInput(device: device)
            else {
                DispatchQueue.main.async { self.showFallback() }
                return
            }

            let session = AVCaptureSession()
            session.sessionPreset = .medium
            guard session.canAddInput(input) else {
                DispatchQueue.main.async { self.showFallback() }
                return
            }
            session.addInput(input)
            self.captureSession = session

            DispatchQueue.main.async { [weak self] in
                self?.attachPreviewLayerIfNeeded(for: session)
            }

            if !self.isStopped {
                session.startRunning()
            }
        }
    }

    func stopSession() {
        sessionQueue.async { [weak self] in
            guard let self = self else { return }
            self.isStopped = true
            if let session = self.captureSession, session.isRunning {
                session.stopRunning()
            }
        }
    }

    deinit {
        let session = captureSession
        let queue = sessionQueue
        queue.async {
            if let session = session, session.isRunning {
                session.stopRunning()
            }
        }
    }
}
