import Foundation
public enum OaArticleLink {
 public static func target(_ url: URL) -> String? {
  guard let c=URLComponents(url:url,resolvingAgainstBaseURL:false),c.scheme=="https",c.host=="zzd.goodsilk.cn",c.port==nil,c.user==nil,c.password==nil,c.fragment==nil,c.percentEncodedPath=="/awards.html" else{return nil}
  guard let q=c.percentEncodedQuery else{return "/awards.html"}
  guard q.range(of:"^id=[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}$",options:.regularExpression) != nil else{return nil}
  return "/awards.html?"+q
 }
 public static func handoff(_ raw:String) -> URL? {
  guard let c=URLComponents(string:raw),c.scheme=="https",c.host=="zzd.goodsilk.cn",c.port==nil,c.user==nil,c.password==nil,c.percentEncodedPath=="/open-from-oa",c.query==nil,c.fragment?.hasPrefix("ticket=")==true else{return nil};return c.url
 }
}
