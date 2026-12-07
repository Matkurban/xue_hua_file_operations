import UIKit

extension UIColor {
    /// Initializes a `UIColor` from a Flutter ARGB 32-bit unsigned integer.
    convenience init(argb32: UInt32) {
        let a = CGFloat((argb32 >> 24) & 0xFF) / 255.0
        let r = CGFloat((argb32 >> 16) & 0xFF) / 255.0
        let g = CGFloat((argb32 >> 8) & 0xFF) / 255.0
        let b = CGFloat(argb32 & 0xFF) / 255.0
        self.init(red: r, green: g, blue: b, alpha: a)
    }
}
